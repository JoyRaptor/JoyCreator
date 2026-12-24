# add_media through Joybot with a video and a sound (bot1f_add_media proved a picture), a missing file and a damaged one,
# then one press of Undo for the whole request. Over the computer bridge: no key, no model. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
PID=emu-sprite-fx-0001; P="files/faditor/projects/$PID"; A="$HERE_LIB/assets/sprite_fx"; M="$HERE_LIB/assets/edge_media"
JCF=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$JCF"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
settle 4
adb shell am force-stop "$PKG"; settle 2
adb shell "mkdir -p '$JCF/Assets'"
adb push "$M/emu_clip.mp4" "$JCF/Assets/emu_clip.mp4" >/dev/null
adb push "$M/emu_tune.mp3" "$JCF/Assets/emu_tune.mp3" >/dev/null
head -c 4000 /dev/urandom > /tmp/broken.mp4; adb push /tmp/broken.mp4 "$JCF/Assets/emu_broken.mp4" >/dev/null
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
# what <name>: how many of each thing the saved project holds, on one line
what() {
    adb shell "run-as $PKG cat $P/project.json" > "$OUT/project_$1.json"
    python3 - "$OUT/project_$1.json" <<'PY'
import json, sys
t = json.load(open(sys.argv[1], encoding="utf-8"))["timeline"]
print(" ".join("%s=%d" % (k, len(v)) for k, v in sorted(t.items()) if isinstance(v, list) and v))
PY
}
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$PID" >/dev/null
settle 25; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_open; B0=$(what before); echo "before: $B0"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room STUDIO --es project_id "$PID" >/dev/null
settle 5; tap_text "Open the door" >/dev/null 2>&1 || shot no_door_button
settle 5
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
[ -n "$CODE" ] || { res "FAIL no bridge code"; exit 0; }
adb forward tcp:7314 tcp:7314 >/dev/null
cat > /tmp/call.py <<'PY'
import json, sys, urllib.request
code, tool, args, good, words = sys.argv[1:6]
def rpc(i, method, params):
    req = urllib.request.Request("http://127.0.0.1:7314/mcp", headers={"Content-Type": "application/json", "Authorization": "Bearer " + code},
        data=json.dumps({"jsonrpc": "2.0", "id": i, "method": method, "params": params}).encode())
    with urllib.request.urlopen(req, timeout=120) as r: return json.loads(r.read().decode() or "{}")
rpc(1, "initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
r = rpc(2, "tools/call", {"name": tool, "arguments": json.loads(args)})
t = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
bad = t.startswith("Error") or "Exception" in t
print(("PASS " if bad == (good == "no") and "Exception" not in t else "FAIL ") + words + "\n     " + t.replace("\n", " ")[:400])
PY
call() { python3 /tmp/call.py "$CODE" "$@" 2>&1 | tail -3 | tee -a "$R"; settle 3; }
call list_media '{}' yes "list_media lists the video and the sound"
call add_media '{"file":"emu_clip.mp4","as":"clip"}' yes "a video in line"; V=$(what clip); echo "after the clip: $V"
call add_media '{"file":"emu_clip.mp4","as":"layer","atMs":500}' yes "a video on top"; L=$(what layer); echo "after the layer: $L"
call add_media '{"file":"emu_tune.mp3","as":"layer","atMs":1000}' yes "a sound"; S=$(what sound); echo "after the sound: $S"
call add_media '{"file":"no_such_file.mp4","as":"clip"}' no "a missing file is refused in words"
call add_media '{"file":"emu_broken.mp4","as":"clip"}' no "a damaged video is refused in words"
E=$(what refused); echo "after the refusals: $E"
[ "$V" != "$B0" ] && [ "$L" != "$V" ] && [ "$S" != "$L" ] && res "PASS each one is saved: $B0 | $V | $L | $S" || res "FAIL not all saved: $B0 | $V | $L | $S"
[ "$E" = "$S" ] && res "PASS the refused files changed nothing" || res "FAIL the refused files changed the project: $S -> $E"
key KEYCODE_BACK; settle 8; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_with_media
tap_text "btn_play" >/dev/null 2>&1; settle 4; shot playing; tap_text "btn_play" >/dev/null 2>&1; settle 2
# calls that come close together are one request, so one Undo (JoybotAgent BURST_MS): a single press must take all three off
tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1; settle 4; shot undo_once
key KEYCODE_HOME; settle 6
U=$(what undone); [ "$U" = "$B0" ] && res "PASS one Undo took the whole request off ($U)" || res "FAIL after one Undo: $U, before: $B0"
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done"
