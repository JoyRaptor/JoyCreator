# FX1-c: the landing half of "VisLab / TextLab -> Studio", driven through Joybot's computer bridge in the Studio room on a
# seeded project (a video clip and a song "Test sound"). add_vislab_look must add a NEW visualizer drawn by a VisLab look,
# moving with the song; add_textlab_title must add a NEW title wearing a TextLab look on its own new lane on top. The
# look names come from each action's own refusal (it lists the looks), so no look name is hard-coded here. Then the saved
# project is read back: what was there before is still there, unchanged. Results: $OUT/result.txt.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
PID=emu-roomsend-0001
seed_projects
# a Joy Creator folder, so VisLab and TextLab read the person's looks (as sprite_bake_joybot.sh); projects stay in the app
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
choose_folder || echo "choose_folder stopped early"
settle 3
adb shell am force-stop "$PKG"; settle 2
python3 - "$PID" <<'PY'
import json, sys
p = json.load(open('/tmp/kbd-b-main.json'))
p["id"] = sys.argv[1]; p["name"] = "TEST room send"
json.dump(p, open('/tmp/roomsend.json', 'w'))
PY
adb push /tmp/roomsend.json /data/local/tmp/rs_project.json >/dev/null
P=files/faditor/projects/$PID
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/rs_project.json $P/project.json && run-as $PKG cp /data/local/tmp/kb_v.mp4 $P/v.mp4 && run-as $PKG cp /data/local/tmp/kb_a.wav $P/a.wav && run-as $PKG cp /data/local/tmp/kb_pic.png $P/pic.png"

adb shell am start -n "$PKG/com.fadcam.ui.faditor.ai.bridge.BridgeActivity" --es room STUDIO --es project_id "$PID" >/dev/null
settle 5
shot bridge_screen
tap_text "Open the door" >/dev/null 2>&1 || { shot no_door_button; }
settle 5
CODE=$(adb shell cat "/data/data/$PKG/shared_prefs/joy_bridge.xml" 2>/dev/null | sed -n 's/.*name="code">\([0-9]*\)<.*/\1/p' | head -1)
[ -n "$CODE" ] || { echo "FAIL no bridge code" | tee -a "$OUT/result.txt"; exit 1; }
adb forward tcp:7314 tcp:7314 >/dev/null
python3 - "$CODE" "$OUT" <<'PY'
import json, re, sys, time, urllib.request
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
def raw(tool, args):
    for _ in range(6):   # VisLab reads its looks in the background; its action says so until they are in
        r = rpc("tools/call", {"name": tool, "arguments": args})
        text = " ".join(c.get("text", "") for c in r.get("result", {}).get("content", []) if c.get("type") == "text") or json.dumps(r)
        if "still loading" not in text: return text
        time.sleep(5)
    return text
def call(tool, args, expect):
    text = raw(tool, args)
    ok = all(e.lower() in text.lower() for e in expect)
    line = ("PASS" if ok else "FAIL") + f" {tool} {json.dumps(args)}" + ("" if ok else f" (wanted {expect!r})")
    print(line); print("   -> " + text)
    results.append(line)
    time.sleep(1)
    return text
rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "emulator-check", "version": "1"}})
names = [t["name"] for t in rpc("tools/list").get("result", {}).get("tools", [])]
for t in ["add_vislab_look", "add_textlab_title"]:
    line = ("PASS" if t in names else "FAIL") + f" listed {t}"
    print(line); results.append(line)

t = call("add_vislab_look", {"look": "zz no such look"}, ["VisLab looks:"])
m = re.search(r"VisLab looks: ([^,.]+)", t)
vis = m.group(1).strip() if m else "Neon"
call("add_vislab_look", {"look": vis, "at": 1000}, ["Brought the VisLab look", "new visualizer", "Test sound", "0:01"])
call("add_vislab_look", {"look": vis, "sound": "zz-none"}, ["No song or clip has the id"])

t = call("add_textlab_title", {"look": "zz no such look", "words": "Hi"}, ["Looks:"])
m = re.search(r"Looks: ([^,.]+)", t)
tl = m.group(1).strip() if m else "Chrome"
call("add_textlab_title", {"look": tl, "words": "SUMMER", "at": 2000, "seconds": 3}, ["SUMMER", "new title", "own lane on top"])
call("add_textlab_title", {"look": tl, "words": "   "}, ["Say what the title should say"])
open(f"{out}/result.txt", "a").write("\n".join(results) + "\n")
json.dump({"vis": vis, "title": tl}, open(f"{out}/looks.json", "w"))
PY
settle 3
adb shell "run-as $PKG cat $P/project.json" > "$OUT/project_after.json" 2>/dev/null
python3 - "$OUT" <<'PY' | tee -a "$OUT/result.txt"
import json, sys
out = sys.argv[1]
looks = json.load(open(f"{out}/looks.json"))
try:
    p = json.load(open(f"{out}/project_after.json"))
except Exception as e:
    print("FAIL the saved project could not be read (%s)" % e); sys.exit(0)
tl = p.get("timeline", {})
waves = tl.get("waveformOverlays", [])
vis = [w for w in waves if w.get("visLook")]
print(("PASS" if len(vis) == 1 else "FAIL") + " one new visualizer drawn by a VisLab look (%d)" % len(vis))
if vis:
    w = vis[0]
    print(("PASS" if w.get("audioSourceRef") == "kb-audio" else "FAIL") + " it moves with the song (%s)" % w.get("audioSourceRef"))
    print(("PASS" if w.get("startMs") == 1000 and w.get("endMs") == 8000 else "FAIL")
          + " it runs from 0:01 to the song's end (%s-%s)" % (w.get("startMs"), w.get("endMs")))
texts = tl.get("textOverlays", [])
new = [t for t in texts if t.get("text") == "SUMMER"]
print(("PASS" if len(new) == 1 else "FAIL") + " one new title SUMMER (%d)" % len(new))
if new:
    t = new[0]
    look = json.dumps(t.get("textLook") or t.get("titleLook") or {})
    print(("PASS" if looks["title"] in look else "FAIL") + " it wears the TextLab look %s" % looks["title"])
    print(("PASS" if t.get("startMs") == 2000 and t.get("endMs") == 5000 else "FAIL")
          + " it shows from 0:02 to 0:05 (%s-%s)" % (t.get("startMs"), t.get("endMs")))
    print(("PASS" if t.get("layerId") else "FAIL") + " it sits on its own lane (%s)" % t.get("layerId"))
    others = [x for x in texts if x.get("id") != t.get("id") and x.get("layerId") == t.get("layerId")]
    print(("PASS" if not others else "FAIL") + " nothing else shares that lane (%d)" % len(others))
print(("PASS" if any(x.get("id") == "kb-picture" for x in texts) else "FAIL") + " the picture already there is still there")
print(("PASS" if [c.get("id") for c in tl.get("clips", [])] == ["kb-clip-1"] else "FAIL") + " the video clip is unchanged")
PY
shot end
adb logcat -d -t 300 | grep -E "FATAL|AndroidRuntime" | head -20
fails=$(grep -c '^FAIL' "$OUT/result.txt" || true)
echo "ROOM_SEND_JOYBOT: $(grep -c '^PASS' "$OUT/result.txt" || true) passed, $fails failed"
[ "$fails" = "0" ]
