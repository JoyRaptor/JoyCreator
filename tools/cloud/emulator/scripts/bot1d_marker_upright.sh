# BOT1-d: "add a marker" on a phone held upright. The Studio is open, then a screen opens over it (here the computer
# bridge, standing in for Joybot's chat, which on an upright phone is its own screen too), so the Studio lets go of the
# project. add_marker must still work; back in the Studio the marker is on the ruler, and ONE press of the Studio's Undo
# takes it back out of bookmarks.json. Before the fix add_marker answered "Open this project in the Studio first".
# Results: $OUT/result.txt (PASS/FAIL lines).
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
marks() { adb shell "run-as $PKG cat files/faditor/projects/$PID/bookmarks.json" 2>/dev/null | tr -d '\r'; }
editor() { adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }

through_intro
settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
echo "project: $PID"
[ -n "$PID" ] || { res "FAIL no demo project"; exit 1; }
adb shell am force-stop "$PKG"; settle 2
echo "marks at start: $(marks)"

editor; shot studio_open
adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room STUDIO --es project_id "$PID" >/dev/null
settle 5
tap_text "Open the door" >/dev/null 2>&1 || { shot no_door_button; dump no_door; }
settle 5
shot bridge_over_studio
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
[ -n "$CODE" ] || { res "FAIL no bridge code"; exit 1; }
adb forward tcp:7314 tcp:7314 >/dev/null
python3 - "$CODE" "$R" <<'PY'
import json, sys, urllib.request
code, out = sys.argv[1], sys.argv[2]
n = [0]
def rpc(method, params=None):
    n[0] += 1
    body = json.dumps({"jsonrpc": "2.0", "id": n[0], "method": method, "params": params or {}}).encode()
    req = urllib.request.Request("http://127.0.0.1:7314/mcp", data=body,
                                 headers={"Content-Type": "application/json", "Authorization": "Bearer " + code})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.loads(r.read().decode() or "{}")
lines = []
def call(tool, args, expect, refuse=None):
    r = rpc("tools/call", {"name": tool, "arguments": args})
    text = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
    ok = all(e.lower() in text.lower() for e in expect) and not (refuse and refuse.lower() in text.lower())
    line = ("PASS" if ok else "FAIL") + f" {tool} {json.dumps(args)}" + ("" if ok else f" (wanted {expect!r})")
    print(line); print("   -> " + text)
    lines.append(line)
rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
call("add_marker", {"at": 2000}, ["Added a marker", "0:02"], refuse="Studio first")
call("list_markers", {}, ["0:02"])
open(out, "a").write("\n".join(lines) + "\n")
PY
M=$(marks); echo "marks after add: $M"
case "$M" in *2000*) res "PASS bookmarks.json holds the marker ($M)" ;; *) res "FAIL bookmarks.json after add_marker: $M" ;; esac

key KEYCODE_BACK; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_with_marker
adb logcat -d | grep -E "AI reload|undo checkpoint" | tail -5
tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1 || { shot no_undo_button; dump no_undo; }
settle 4
shot studio_undone
M=$(marks); echo "marks after the Studio's Undo: $M"
case "$M" in *2000*) res "FAIL the Studio's Undo left the marker ($M)" ;; *) res "PASS one Undo in the Studio took the marker back ($M)" ;; esac
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
