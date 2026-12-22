# BOT1-f: add_media through Joybot. A picture lies in the Joy Creator folder's Assets; over the computer bridge (no key, no
# model) list_media must offer it and add_media must put it on top as a layer, saved in the project; back in the Studio ONE
# press of Undo takes it off. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
PID=emu-sprite-fx-0001; P="files/faditor/projects/$PID"; A="$HERE_LIB/assets/sprite_fx"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
settle 4
JCF=/sdcard/Documents/JoyCreatorTest     # the folder picked IS the Joy Creator folder; Assets at its top is found by name
adb shell "ls -a $JCF" | tr -d '\r' | grep -q "^\.joy" || { adb shell "ls -la $JCF"; echo "note: no .joy* file in the folder yet"; }
adb shell am force-stop "$PKG"; settle 2
adb shell "mkdir -p '$JCF/Assets'"
adb push "$A/sheet.png" "$JCF/Assets/emu_star_picture.png" >/dev/null
adb shell "ls -laR '$JCF'" > "$OUT/folder.txt"
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
layers() {   # layers <name>: how many text/picture overlays the saved project holds (the fixture's own stay the same)
    adb shell "run-as $PKG cat $P/project.json" > "$OUT/project_$1.json"
    python3 -c "import json,sys; print(len(json.load(open(sys.argv[1], encoding='utf-8'))['timeline'].get('textOverlays', [])))" "$OUT/project_$1.json"
}
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$PID" >/dev/null
settle 25; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_open
N0=$(layers before); echo "overlays before: $N0"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room STUDIO --es project_id "$PID" >/dev/null
settle 5; tap_text "Open the door" >/dev/null 2>&1 || shot no_door_button
settle 5
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
[ -n "$CODE" ] || { res "FAIL no bridge code"; exit 0; }
adb forward tcp:7314 tcp:7314 >/dev/null
python3 - "$CODE" <<'PY' | tee -a "$R"
import json, sys, urllib.request
n = [0]
def rpc(method, params):
    n[0] += 1
    req = urllib.request.Request("http://127.0.0.1:7314/mcp", headers={"Content-Type": "application/json", "Authorization": "Bearer " + sys.argv[1]},
        data=json.dumps({"jsonrpc": "2.0", "id": n[0], "method": method, "params": params}).encode())
    with urllib.request.urlopen(req, timeout=120) as r: return json.loads(r.read().decode() or "{}")
def call(tool, args, expect, words):
    r = rpc("tools/call", {"name": tool, "arguments": args})
    t = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
    print(("PASS " if all(e.lower() in t.lower() for e in expect) else "FAIL ") + words + "\n     " + t.replace("\n", " ")[:300])
rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
call("list_media", {}, ["emu_star_picture"], "list_media offers the picture in Assets")
call("add_media", {"file": "emu_star_picture.png", "as": "layer", "atMs": 0}, ["on top as a new layer"], "add_media puts it on top as a layer")
PY
settle 4
N1=$(layers added); echo "overlays after add_media: $N1"
[ "$N1" = "$((N0 + 1))" ] && res "PASS the saved project has one more layer ($N0 -> $N1)" || res "FAIL layers in the saved project: $N0 -> $N1"
key KEYCODE_BACK; settle 8; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_with_picture
tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1 || shot no_undo_button
settle 5; shot studio_undone
key KEYCODE_HOME; settle 6        # leaving the Studio saves
N2=$(layers undone); echo "overlays after one Undo: $N2"
[ "$N1" != "$N0" ] && [ "$N2" = "$N0" ] && res "PASS one Undo took the picture off ($N1 -> $N2)" || res "FAIL after one Undo: $N0 -> $N1 -> $N2"
res "LOOK studio_with_picture: the star picture is on the canvas and has its own lane"
echo "script done"
