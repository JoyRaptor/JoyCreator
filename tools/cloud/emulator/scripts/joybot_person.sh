# P110: "here's my family, find my mom, cut her out and draw hearts and stars around her", in the real app through Joybot's
# computer bridge, the way a connected AI calls it. The family is drawn (nobody real): assets/person/drawn_family.jpg, three
# people in a park; the same picture lying on its side with a camera's "turn me" note must come out the same.
# The made pictures are pulled beside the answers.
# The body model's library is ARM only: on the cloud's x86 emulator the answer is "doesn't work on this phone", nothing is
# made, and the finding itself is proven on a phone (PeopleFinderPhoneTest).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
# the system file picker must be awake before the folder step, or it opens blank (as folder_trash.sh / pack_brush.sh)
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
settle 3
shot lobby_after_folder
JCF=$(adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 2 -type d" 2>/dev/null | tr -d '\r' | grep -i "joy creator" | head -1)
echo "joy creator folder: ${JCF:-not found}"
for f in drawn_family drawn_family_side; do adb push "$HERE_LIB/assets/person/$f.jpg" "${JCF:-/sdcard/Documents/JoyCreatorTest}/$f.jpg" >/dev/null && echo "pushed $f"; done
adb shell am force-stop "$PKG"; settle 3   # the Library reads the folder afresh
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
names = [t["name"] for t in rpc("tools/list").get("result", {}).get("tools", [])]
results.append(("PASS" if "cut_out_person" in names else "FAIL") + " listed cut_out_person")
call("list_library", {"query": "drawn_family"}, expect="drawn_family", name="library_find")
# nobody named: it says who stands where and makes nothing
arm = "arm" in subprocess.run(["adb", "shell", "getprop", "ro.product.cpu.abilist"], capture_output=True, text=True, timeout=40).stdout
print("this device can run the body model: %s" % arm)
if not arm:
    call("cut_out_person", {"item": "drawn_family", "who": "middle"}, expect="work on this phone", name="no_model")
    call("list_library", {"query": "drawn_family person"}, name="nothing_made")
    call("joybrush_place_picture", {"item": "drawn_family", "place": "all"}, expect="new layer", name="place_photo")
    with open(f"{out}/result.txt", "w") as f: f.write("\n".join(results) + "\n")
    print("SUMMARY: %d PASS, %d FAIL; the cut-out itself was not run here" % (sum(x.startswith("PASS") for x in results), sum(x.startswith("FAIL") for x in results)))
    sys.exit(0)
call("cut_out_person", {"item": "drawn_family"}, expect=["3 people", "1 at the left", "2 in the middle", "3 at the right", "Nothing is cut yet"], name="who")
call("cut_out_person", {"item": "drawn_family", "who": "my mom"}, expect="say which one", name="mom_unclear")
call("cut_out_person", {"item": "drawn_family", "who": "middle", "around": "hearts and stars"},
     expect=["Cut out person 2 from the left, of 3", "the photo is unchanged", "hearts and stars round them"], name="mom_cut")
call("cut_out_person", {"item": "drawn_family_side", "who": "the one in the middle"}, expect="Cut out person 2 from the left, of 3", name="side_cut")
call("cut_out_person", {"item": "drawn_family", "who": "everyone", "around": "stars", "color": "#00B3C7"}, expect=["all 3 people", "stars round them"], name="all_cut")
call("cut_out_person", {"item": "drawn_family", "who": "2", "around": "balloons"}, expect="hearts, stars, or hearts and stars", name="around_refused")
call("list_library", {"query": "drawn_family person 2"}, expect=["cut out", "hearts and stars"], name="library_made")
# put together in a drawing: photo, person, hearts, each its own layer
call("joybrush_place_picture", {"item": "drawn_family", "place": "all"}, expect="new layer", name="place_photo")
call("joybrush_place_picture", {"item": "drawn_family person 2 hearts and stars", "place": "all"}, expect="new layer", name="place_hearts")
call("joybrush_place_picture", {"item": "drawn_family person 2 cut out", "place": "all"}, expect="new layer", name="place_person")
time.sleep(3)
shot("together")
with open(f"{out}/result.txt", "w") as f: f.write("\n".join(results) + "\n")
print("SUMMARY: %d PASS, %d FAIL" % (sum(r.startswith("PASS") for r in results), sum(r.startswith("FAIL") for r in results)))
PY
code=$?
adb shell "find /sdcard/Documents/JoyCreatorTest -name 'drawn_family *.png'" 2>/dev/null | tr -d '\r' | while read -r f; do adb pull "$f" "$OUT/made_$(basename "$f" | tr ' ' '_')" </dev/null >/dev/null 2>&1; done
ls "$OUT" | grep made_ || echo "no made pictures found"
shot end
adb logcat -d -t 600 > "$OUT/logcat_tail.txt" 2>&1 || true
echo "script done ($code)"
