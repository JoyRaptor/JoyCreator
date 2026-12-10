# BOT4-e: Joybot bakes a sprite sheet (bake_sprite_sheet, SpriteLab's own Bake) and makes a GIF of its animation
# (sprite_to_gif), driven through the computer bridge in the Studio room on a seeded project: a 4x4 star sheet
# "Stars" with one saved animation "Walk". Checks the answers, then reads the saved project: a second sheet
# "Stars baked" with the Walk animation, its picture a real PNG in the project's assets, the original untouched; and the
# GIF kept in the Library is a real GIF. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
PID=emu-bake-0001
# a Joy Creator folder, so sprite_to_gif's GIF has a home (as joybot_jb_hands.sh); projects stay in the app's storage
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
settle 3
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/bake_project.json "$PID" <<'PY'
import json, sys
p = json.load(open(sys.argv[1], encoding="utf-8"))
p["id"] = sys.argv[3]; p["name"] = "Bake test"
p["spriteSheets"][0]["presets"] = [{"id": "walk", "name": "Walk", "type": "loop", "fps": 8.0, "frames": [0, 1, 2, 3]}]
json.dump(p, open(sys.argv[2], "w", encoding="utf-8"))
PY
adb push /tmp/bake_project.json /data/local/tmp/bk_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/bk_sheet.png >/dev/null
P=files/faditor/projects/$PID
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/bk_project.json $P/project.json && run-as $PKG cp /data/local/tmp/bk_sheet.png $P/sheet.png"

adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room STUDIO --es project_id "$PID" >/dev/null
settle 5
shot bridge_screen
tap_text "Open the door" >/dev/null 2>&1 || { shot no_door_button; dump no_door; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
settle 5
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
[ -n "$CODE" ] || { echo "FAIL no bridge code" | tee -a "$OUT/result.txt"; exit 1; }
adb forward tcp:7314 tcp:7314 >/dev/null
python3 - "$CODE" "$OUT" <<'PY'
import json, sys, time, urllib.request
code, out = sys.argv[1], sys.argv[2]
n = [0]
def rpc(method, params=None):
    n[0] += 1
    body = json.dumps({"jsonrpc": "2.0", "id": n[0], "method": method, "params": params or {}}).encode()
    req = urllib.request.Request("http://127.0.0.1:7314/mcp", data=body,
                                 headers={"Content-Type": "application/json", "Authorization": "Bearer " + code})
    with urllib.request.urlopen(req, timeout=180) as r:
        return json.loads(r.read().decode() or "{}")
results = []
def call(tool, args, expect):
    r = rpc("tools/call", {"name": tool, "arguments": args})
    text = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
    ok = all(e.lower() in text.lower() for e in expect)
    line = ("PASS" if ok else "FAIL") + f" {tool} {json.dumps(args)}" + ("" if ok else f" (wanted {expect!r})")
    print(line); print("   -> " + text)
    results.append(line)
    time.sleep(1)
rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
names = [t["name"] for t in rpc("tools/list").get("result", {}).get("tools", [])]
for t in ["bake_sprite_sheet", "sprite_to_gif"]:
    results.append(("PASS" if t in names else "FAIL") + f" listed {t}")
call("bake_sprite_sheet", {"sheet": "Stars", "fit": "sideways"}, ["fit must be one of", "sideways"])
call("bake_sprite_sheet", {"sheet": "No such sheet zz"}, ["Stars"])
call("bake_sprite_sheet", {"sheet": "Stars", "columns": 2}, ["Baked", "Stars baked", "2×", "1 animation", "original is unchanged"])
call("sprite_to_gif", {"sheet": "Stars baked", "animation": "Walk", "name": "Joybot bake test"}, ["Made a GIF", "4 frames"])
with open(f"{out}/result.txt", "a") as f: f.write("\n".join(results) + "\n")
PY
settle 3
adb shell "run-as $PKG cat files/faditor/projects/$PID/project.json" > "$OUT/project_after.json" 2>/dev/null
adb shell "run-as $PKG ls -l files/faditor/projects/$PID/assets" 2>&1 | tee "$OUT/assets.txt"
BAKED=$(adb shell "run-as $PKG ls files/faditor/projects/$PID/assets" 2>/dev/null | tr -d '\r' | grep -m1 'baked.*\.png')
[ -n "$BAKED" ] && adb shell "run-as $PKG cat files/faditor/projects/$PID/assets/$BAKED" > "$OUT/baked.png" 2>/dev/null
GIF=$(adb shell "find /storage/emulated/0/Documents -name 'Joybot bake test*.gif' 2>/dev/null; run-as $PKG find files -name 'Joybot bake test*.gif' 2>/dev/null" | tr -d '\r' | head -1)
echo "gif: $GIF"
case "$GIF" in
    /storage*) adb shell cat "\"$GIF\"" > "$OUT/bake_test.gif" 2>/dev/null ;;
    files*) adb shell "run-as $PKG cat '$GIF'" > "$OUT/bake_test.gif" 2>/dev/null ;;
esac
python3 - "$OUT" <<'PY' | tee -a "$OUT/result.txt"
import json, os, sys
out = sys.argv[1]
try:
    p = json.load(open(f"{out}/project_after.json", encoding="utf-8"))
    sheets = p.get("spriteSheets", [])
except Exception as e:
    sheets = []; print("FAIL the saved project could not be read: %s" % e)
names = [s.get("name") for s in sheets]
print(("PASS" if len(sheets) == 2 and "Stars baked" in names else "FAIL") + " the project now holds Stars and Stars baked: %s" % names)
orig = next((s for s in sheets if s.get("name") == "Stars"), {})
print(("PASS" if orig.get("sheetUri") == "project://sheet.png" and orig.get("cols") == 4 else "FAIL")
      + " the original sheet is untouched (%s, %s cols)" % (orig.get("sheetUri"), orig.get("cols")))
baked = next((s for s in sheets if s.get("name") == "Stars baked"), {})
print(("PASS" if [x.get("name") for x in baked.get("presets", [])] == ["Walk"] else "FAIL")
      + " the baked sheet carries the Walk animation: %s" % [x.get("name") for x in baked.get("presets", [])])
print(("PASS" if baked.get("cols") == 2 else "FAIL") + " the baked grid is 2 columns wide (%s)" % baked.get("cols"))
b = open(f"{out}/baked.png", "rb").read() if os.path.exists(f"{out}/baked.png") else b""
print(("PASS" if b[:8] == b"\x89PNG\r\n\x1a\n" else "FAIL") + " the baked picture is a PNG in the project's assets (%d bytes)" % len(b))
g = open(f"{out}/bake_test.gif", "rb").read() if os.path.exists(f"{out}/bake_test.gif") else b""
print(("PASS" if g[:6] == b"GIF89a" else "FAIL") + " the GIF kept in the Library is a GIF (%d bytes)" % len(g))
PY
shot end
adb logcat -d -t 300 | grep -E "FATAL|AndroidRuntime" | head -20
# grep -c exits 1 when it counts nothing, so the tally never decides the exit: the fail count does
fails=$(grep -c '^FAIL' "$OUT/result.txt" || true)
echo "SPRITE_BAKE_JOYBOT: $(grep -c '^PASS' "$OUT/result.txt" || true) passed, $fails failed"
[ "$fails" = "0" ]
