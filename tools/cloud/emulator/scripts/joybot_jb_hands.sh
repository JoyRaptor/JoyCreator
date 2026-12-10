# BOT4-b: Joybot's JoyBrush hands in the real app, driven through Joybot's computer bridge (MCP over adb forward), the way a
# connected AI calls them: guides (radial symmetry), undo / redo by voice, paper, draw, Select on lines, Send to Studio.
# Each answer is printed and saved (mcp_*.json); shots show the canvas between steps. No live AI model is involved.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
# the system file picker must be awake before the folder step, or it opens blank (as folder_trash.sh / pack_brush.sh)
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
settle 3
shot lobby_after_folder
# a picture for the cut-out: a red disc with a soft rim on a plain off-white sheet, put in the Joy Creator folder
python3 - /tmp/cutout_test_disc.png <<'PNG'
import struct, sys, zlib
w, h = 400, 300
rows = []
for y in range(h):
    row = bytearray([0])
    for x in range(w):
        d = ((x - 200) ** 2 + (y - 150) ** 2) ** 0.5
        a = max(0.0, min(1.0, 90.5 - d))
        bg = (246, 243, 236); fg = (208, 32, 32)
        row += bytes(int(fg[i] * a + bg[i] * (1 - a)) for i in range(3))
    rows.append(bytes(row))
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(b"".join(rows))) + chunk(b"IEND", b""))
PNG
JCF=$(adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 2 -type d" 2>/dev/null | tr -d '\r' | grep -i "joy creator" | head -1)
echo "joy creator folder: ${JCF:-not found}"
adb push /tmp/cutout_test_disc.png "${JCF:-/sdcard/Documents/JoyCreatorTest}/cutout_test_disc.png" >/dev/null && echo "pushed the cut-out test picture"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 14
for label in "Got it" "Not now" "Skip" "Continue"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
shot joybrush_open
# the bridge's own screen, told it is JoyBrush that is open; open the door (starts the foreground server)
adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room JOYBRUSH >/dev/null
settle 5
shot bridge_screen
tap_text "Open the door" >/dev/null 2>&1 || { shot no_door_button; dump no_door; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
settle 5
shot door_open
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
echo "bridge code found: ${CODE:+yes}"
[ -n "$CODE" ] || { echo "FAIL no bridge code"; adb shell ls "/data/data/$PKG/shared_prefs/" ; exit 1; }
key KEYCODE_BACK; settle 4
shot back_on_canvas
adb forward tcp:7314 tcp:7314 >/dev/null
python3 - "$CODE" "$OUT" <<'PY'
import json, sys, time, urllib.request, subprocess
code, out = sys.argv[1], sys.argv[2]
url = "http://127.0.0.1:7314/mcp"
n = [0]
def rpc(method, params=None):
    n[0] += 1
    body = json.dumps({"jsonrpc": "2.0", "id": n[0], "method": method, "params": params or {}}).encode()
    req = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json", "Authorization": "Bearer " + code})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.loads(r.read().decode() or "{}")
def shot(name):
    with open(f"{out}/mcp_{n[0]:02d}_{name}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=40).stdout)
results = []
def call(tool, args=None, expect=None, name=None):
    r = rpc("tools/call", {"name": tool, "arguments": args or {}})
    text = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
    ok = expect is None or all(e.lower() in text.lower() for e in ([expect] if isinstance(expect, str) else expect))
    tag = "PASS" if ok else "FAIL"
    line = f"{tag} {tool} {json.dumps(args or {})}" + ("" if ok else f" (wanted {expect!r})")
    print(line); print("   -> " + text.replace("\n", "\n      "))
    results.append(line)
    with open(f"{out}/mcp_{n[0]:02d}_{tool}.json", "w") as f: json.dump({"args": args, "answer": text}, f, indent=1)
    time.sleep(1.5)
    shot(name or tool)
    return text
init = rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
print("initialize:", json.dumps(init)[:200])
tools = rpc("tools/list").get("result", {}).get("tools", [])
names = [t["name"] for t in tools]
for t in ["joybrush_undo", "joybrush_guides", "joybrush_paper", "joybrush_send_to_studio", "joybrush_select", "joybrush_trace", "cut_out_picture",
          "joybrush_brush_knobs", "joybrush_tune_brush", "joybrush_make_brush"]:
    line = ("PASS" if t in names else "FAIL") + f" listed {t}"; print(line); results.append(line)
call("where_am_i", name="where")
call("joybrush_describe", expect="Guides", name="describe_start")
# 1. guides, then undo / redo by voice (guide edits are steps the top bar walks)
call("joybrush_guides", {"lines": ["radial 8"]}, expect="radial symmetry", name="radial8")
call("joybrush_describe", expect="radial symmetry ×8", name="describe_radial")
call("joybrush_undo", {}, expect="Pressed Undo 1", name="undo_guide")
call("joybrush_describe", expect="No guides", name="describe_after_undo")
call("joybrush_undo", {"redo": True}, expect="Pressed Redo 1", name="redo_guide")
call("joybrush_describe", expect="radial symmetry ×8", name="describe_after_redo")
call("joybrush_guides", {"lines": ["spiral"]}, expect="Not “spiral”", name="guide_refused")
call("joybrush_guides", {"lines": ["off all", "grid 50"]}, expect="grid 50 px", name="grid")
call("joybrush_guides", {"lines": ["clear"]}, expect="No guides on", name="clear")
# 2. paper (one Undo step of its own: wait out the bridge's 30 s burst so it is not merged with the next one)
time.sleep(32)
call("joybrush_paper", {}, expect="Looks:", name="paper_list")
call("joybrush_paper", {"lines": ["colour #F4EBD9"]}, expect="#F4EBD9", name="paper_flat")
call("joybrush_describe", expect="flat #F4EBD9", name="describe_paper")
call("joybrush_paper", {"lines": ["look velvet-nonsense"]}, expect="No paper look", name="paper_refused")
time.sleep(32)
# 3. paint, trace it into editable lines with a line brush, then select them, turn and recolour them
call("joybrush_draw", {"shapes": ["line 20,30 80,30", "rect 30,45 40,20"]}, expect="Drew 2", name="drawn")
listing = call("joybrush_brush", {"brush": "no-such-brush-xyz"}, name="brush_list")
import re
liner = None
for want in ["Ink", "Pen", "Liner", "Marker", "Pencil"]:
    m = re.search(r"([A-Z][\w' -]*" + want + r"[\w' -]*)", listing)
    if m: liner = m.group(1).strip(); break
print("line brush to try:", liner)
if liner: call("joybrush_brush", {"brush": liner}, name="line_brush")
call("joybrush_trace", {"region": "10,20 80,60"}, expect="editable line", name="traced")
sel = call("joybrush_select", {"lines": ["all"]}, name="select_all")
if "no editable lines" in sel.lower():
    print("NOTE: the brush in hand paints pixels, not lines; the Select steps below are expected to refuse")
call("joybrush_select", {"lines": ["rotate 30", "recolour #E0115F", "scale 1.2"]}, name="select_turn")
call("joybrush_select", {"lines": ["last 1", "move 0,10"]}, name="select_move")
call("joybrush_select", {"lines": ["wiggle"]}, expect="Not “wiggle”", name="select_refused")
call("joybrush_select", {"lines": ["none"]}, expect="Nothing is selected", name="select_none")
time.sleep(32)
call("joybrush_undo", {"steps": 3}, expect="Undo", name="undo3")
call("joybrush_describe", name="describe_end")
# 3b. P111: a vector logo on its own layer, with the line brush still in hand: star, hexagon, arc and a two-part SVG path
time.sleep(32)
call("joybrush_layers", {"lines": ["add Logo"]}, expect="Logo", name="logo_layer")
LOGO = ["star 50,40 18 5 0.45", "ngon 50,40 26 6", "arc 50,40 32 200 340",
        "svg M 30 75 C 40 65 60 65 70 75 M 35 82 L 65 82"]
# a brush that paints pixels must refuse lines=true in words; try the line-ish brushes until one makes editable lines
brushes = [m.group(1).strip() for m in re.finditer(r"([A-Z][\w' -]*?) \(lines\)", listing)][:3]
if not brushes: results.append("FAIL the brush list marks no brush as able to draw lines")
for want in ["Ink", "Liner", "Pen", "Marker", "Pencil", "Line"]:
    for m in re.finditer(r"([A-Z][\w' -]*" + want + r"[\w' -]*)", listing):
        b = m.group(1).strip()
        if b not in brushes: brushes.append(b)
drew = False
refused_honestly = False
for b in brushes[:8]:
    call("joybrush_brush", {"brush": b}, name="logo_brush")
    ans = call("joybrush_draw", {"shapes": LOGO, "lines": True}, name="logo_try")
    if "Drew 5 strokes" in ans and "editable lines." in ans:
        print("logo drawn as editable lines with", b); drew = True; break
    if "can't make editable lines" in ans: refused_honestly = True; continue
    print("logo draw answered neither lines nor the honest refusal:", ans[:200]); break
results.append(("PASS" if drew else "FAIL") + f" logo drawn as editable lines (brushes tried: {brushes[:8]})")
if refused_honestly: results.append("PASS a pixel brush refused lines=true in words")
# 3c. BOT4-c: the logo's part of the page as a picture (with its paper), then the cut-out takes the paper away
call("joybrush_picture", {"region": "10,5 80,85", "paper": True, "name": "Logo test"}, expect=["Kept that part", "unchanged"], name="logo_picture")
call("joybrush_picture", {"region": "200,200 10,10"}, expect="off the page", name="logo_picture_refused")
call("list_library", {"query": "Logo test"}, expect="Logo test", name="logo_in_library")
call("cut_out_picture", {"item": "Logo test"}, expect="Cut out", name="logo_cut_out")
# 3d. BOT4-c: the cut-out comes back into the drawing as paint on its own layer, settled where it was put
call("joybrush_place_picture", {"item": "Logo test cut out", "place": "55,55 40,40"}, expect=["new layer", "Undo and place it again"], name="place_cut_out")
call("joybrush_place_picture", {"item": "no such picture zz"}, expect="Nothing in the Library is called", name="place_refused")
call("joybrush_layers", {"lines": ["select Logo"]}, expect="Logo", name="back_to_logo")
shot("placed")
call("joybrush_draw", {"shapes": ["svg M 10 10 L 20"]}, expect="missing a number", name="logo_bad_path")
call("joybrush_select", {"lines": ["last 9"]}, expect="newest 5 lines", name="logo_lines")
call("joybrush_select", {"lines": ["recolour #00B3C7", "group", "none"]}, name="logo_recolour")
shot("logo")
# 3e. P064: Joybot the brush maker. Reads the brush in hand's sliders, tunes one (tried first), refuses a tuning that draws
#     nothing, makes a new brush from it (tried first, saved with the person's brushes, put in hand), keeps the trial pictures.
knobs = call("joybrush_brush_knobs", {}, expect=["settings", "%"], name="p064_knobs")
call("joybrush_brush_knobs", {"brush": "no-such-brush-xyz"}, expect="No brush is called", name="p064_knobs_refused")
labels = [m.group(1).strip() for m in re.finditer(r"^\S+: ([^=\n]+?) = \d+%", knobs, re.M)]
print("sliders:", labels)
if not labels: results.append("FAIL the brush in hand listed no sliders")
pick = next((l for l in labels if l.lower() in ("hardness", "flow", "size jitter")), labels[0] if labels else "Hardness")
call("joybrush_tune_brush", {"settings": ["Sparkle 50"]}, expect="no setting called", name="p064_tune_unknown")
call("joybrush_tune_brush", {"settings": [pick + " 40"]}, expect=["Tuned", "I tried it first", "Reset to factory"], name="p064_tuned")
call("joybrush_brush_knobs", {}, expect=pick + " = 40%", name="p064_knobs_after")
if "Flow" in labels:
    call("joybrush_tune_brush", {"settings": ["Flow 0"]}, expect="drew nothing", name="p064_tune_refused")
call("joybrush_make_brush", {"name": "Joybot test brush", "settings": [pick + " 70"]},
     expect=["Made the brush", "Joybot test brush", "I tried it first"], name="p064_made")
call("joybrush_brush_knobs", {"brush": "Joybot test brush"}, expect=["Joybot test brush", pick + " = 70%"], name="p064_made_knobs")
call("joybrush_make_brush", {"name": "Joybot test brush"}, expect="already a brush", name="p064_make_refused")
call("joybrush_describe", expect="Joybot test brush", name="p064_in_hand")
call("joybrush_draw", {"shapes": ["line 15,90 85,90"]}, expect="Drew 1", name="p064_drawn_with_it")
call("list_library", {"query": "trial"}, expect="trial", name="p064_trial_pictures")
# 4. the cut-out: a Library picture's plain background taken off, kept as a new picture beside it
call("list_library", {"query": "cutout_test"}, name="library_find")
call("cut_out_picture", {"item": "cutout_test_disc"}, expect=["Cut out", "the original is unchanged"], name="cut_out")
call("list_library", {"query": "cut out"}, expect="cut out", name="library_has_cutout")
call("cut_out_picture", {"item": "cutout_test_disc", "tolerance": 1.0}, expect="whole picture", name="cut_out_refused")
# 4a. BOT4-d: a picture the AI designs as SVG, drawn by the app (no picture model), kept in the Library
BADGE = ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200">'
         '<defs><linearGradient id="g"><stop offset="0" stop-color="#E0115F"/><stop offset="1" stop-color="#00B3C7"/></linearGradient></defs>'
         '<circle cx="100" cy="100" r="90" fill="url(#g)"/><polygon points="100,30 120,85 175,85 130,118 148,172 100,140 52,172 70,118 25,85 80,85" fill="white"/>'
         '<text x="100" y="196" font-size="18" text-anchor="middle" fill="#222">JOY</text><filter id="f"/></svg>')
call("design_picture", {"svg": BADGE, "name": "Joybot test badge", "size": 512, "keep_svg": True},
     expect=["Drew 3 shapes", "Joybot test badge.png", "512", "Skipped", "gradients"], name="design")
call("design_picture", {"svg": "a star please", "name": "nope"}, expect="isn't SVG", name="design_refused")
call("list_library", {"query": "Joybot test badge"}, expect="Joybot test badge", name="design_in_library")# 4b. W1-P071: the AI hands the person a file (an SVG it wrote), reads it back, and opens the share sheet for it
SVG = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><circle cx="50" cy="50" r="40" fill="#00B3C7"/></svg>'
call("save_file", {"name": "Joybot test logo", "ending": "svg", "text": SVG}, expect=["Kept it as", "Joybot test logo.svg"], name="file_saved")
call("save_file", {"name": "bad", "ending": "exe", "text": "x"}, expect="I can keep text files", name="file_refused")
call("read_file", {"item": "Joybot test logo"}, expect="circle cx", name="file_read")
call("read_file", {"item": "Logo test"}, expect="isn't a text file", name="file_read_refused")
call("share_item", {"item": "Joybot test logo"}, expect="share sheet", name="file_share")
time.sleep(4)
shot("share_sheet")
top = subprocess.run(["adb", "shell", "dumpsys activity activities | grep -m1 -E \"mResumedActivity|topResumedActivity\""], capture_output=True, text=True, timeout=40).stdout
results.append(("PASS" if ("Chooser" in top or "Resolver" in top or "intentresolver" in top.lower()) else "FAIL") + " the share sheet opened: " + top.strip()[-90:])
subprocess.run(["adb", "shell", "input", "keyevent", "4"], timeout=20)
time.sleep(4)
# 5. BOT4-c: an animation made by Joybot goes to Studio as a sprite sheet (the board export sheet's own Send to Studio).
#    Plain joybrush_send_to_studio passed in earlier runs (48384129954, 48396032277); only one room hand-off fits at the end.
call("joybrush_frames", {"lines": ["new board Walk"]}, expect="Walk", name="anim_board")
call("joybrush_draw", {"shapes": ["circle 30,50 8"]}, name="anim_f1")
call("joybrush_frames", {"lines": ["add blank"]}, name="anim_add")
call("joybrush_draw", {"shapes": ["circle 60,50 8"]}, name="anim_f2")
call("joybrush_send_board", {"board": "no such board zz"}, expect="No board is called", name="board_refused")
call("joybrush_send_board", {"board": "Walk", "to": "the moon"}, expect="studio or spritelab", name="board_bad_room")
call("joybrush_send_board", {"board": "Walk"}, expect=["sprite sheet", "2 frames"], name="board_sent")
time.sleep(15)
shot("after_send")
top = subprocess.run(["adb", "shell", "dumpsys activity activities | grep -m1 -E \"mResumedActivity|topResumedActivity\""], capture_output=True, text=True, timeout=40).stdout
results.append(("PASS" if (top.strip() and "JoyBrush" not in top) else "FAIL") + " JoyBrush handed the board over to Studio: " + top.strip()[-90:])
# 6. P067/P068: another AI app opens with a ready-made prompt copied (no ChatGPT app on the emulator: its website opens).
call("open_ai_app", {"app": "Midjourney", "prompt": "x"}, expect="no AI app called", name="aiapp_refused")
call("open_ai_app", {"app": "chat gpt", "prompt": "A watercolour fox in snow"}, expect=["Opened ChatGPT", "prompt copied"], name="aiapp_open")
time.sleep(6)
shot("ai_app_opened")
top = subprocess.run(["adb", "shell", "dumpsys activity activities | grep -m1 -E \"mResumedActivity|topResumedActivity\""], capture_output=True, text=True, timeout=40).stdout
results.append(("PASS" if (top.strip() and "fadcam" not in top and "joycreator" not in top) else "FAIL") + " the AI app or its website is in front: " + top.strip()[-90:])
with open(f"{out}/result.txt", "w") as f: f.write("\n".join(results) + "\n")
print("SUMMARY: %d PASS, %d FAIL" % (sum(r.startswith("PASS") for r in results), sum(r.startswith("FAIL") for r in results)))
PY
code=$?
shot end
adb logcat -d -t 400 > "$OUT/logcat_tail.txt" 2>&1 || true
echo "script done ($code)"
