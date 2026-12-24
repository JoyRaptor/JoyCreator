# BOT3-c: the revision guard in JoyBrush, on the real canvas, with a pretend AI service (pretend_ai.py; no key, no model).
# Run 1 (control): Joybot reads the drawing and adds a layer, nobody touches anything: the step goes through.
# Run 2 (control): the person closes the chat while his next answer is on its way but touches nothing: it goes through too.
# Run 3: Joybot reads, and while his next answer is on its way a person closes the chat and taps "+" in the layer column.
# His step must be held ("The drawing changed while I was working"), the re-read it asks for must be answered, and the
# step after that must go through. Results: $OUT/result.txt; every request the app sent is in $OUT/<run>.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
PLUS="Add a layer above this one"
seen() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
SRV=""
stop_srv() { [ -n "$SRV" ] && kill "$SRV" 2>/dev/null; SRV=""; }
trap stop_srv EXIT
serve() {   # serve <name>: the turns come on stdin
    stop_srv; W="$OUT/$1"; mkdir -p "$W"; cat > "$W/turns.json"
    python3 "$HERE_LIB/pretend_ai.py" 18080 "$W/turns.json" "$W" > "$W/service.txt" 2>&1 & SRV=$!
    sleep 1; adb reverse tcp:18080 tcp:18080 >/dev/null
}
# over_studio: open over the screen that is there (without it the door closes JoyBrush first)
ask() { adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room joybot-chat --es chat_room JOYBRUSH --ez over_studio true --es ask '$1'" >/dev/null; }
wait_file() { local i; for i in $(seq 1 "$2"); do [ -e "$1" ] && return 0; sleep 1; done; return 1; }
# The screen in front, asked of the system: a screen dump fails while Joybot is moving and then shows the one before it.
in_front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$1"; }
# Back only while the chat is the one in front, then wait: on a slow machine a second Back would leave the app.
to_canvas() {
  local i
  for i in $(seq 1 30); do
    in_front JoyBrushActivity && return 0
    in_front ChatAssistantActivity && key KEYCODE_BACK
    sleep 2
  done
  in_front JoyBrushActivity
}

through_intro; settle 3
# point Joybot at the pretend service, as "your own server" in his settings does
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" > /tmp/prefs.xml 2>/dev/null
python3 - <<'PY'
import os, xml.etree.ElementTree as ET
p = "/tmp/prefs.xml"
root = ET.parse(p).getroot() if os.path.getsize(p) else ET.Element("map")
for e in list(root):
    if e.get("name") in ("ai_base_url", "ai_model"): root.remove(e)
for k, v in (("ai_base_url", "http://127.0.0.1:18080/v1"), ("ai_model", "pretend/model")):   # a server of your own needs a model picked
    e = ET.SubElement(root, "string", name=k); e.text = v
ET.ElementTree(root).write(p, encoding="utf-8", xml_declaration=True)
PY
adb push /tmp/prefs.xml /data/local/tmp/app_prefs.xml >/dev/null
adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/app_prefs.xml shared_prefs/app_prefs.xml"
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybrush-new >/dev/null
settle 25
for l in "Got it" "Not now" "Skip"; do tap_text "$l" >/dev/null 2>&1 && settle 2; done
seen "$PLUS" || { tap_text "=Layers" >/dev/null 2>&1; settle 3; }
shot canvas
seen "$PLUS" || { python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 > "$OUT/canvas.txt"; res "FAIL setup: the layer column's + is not on screen"; exit 0; }

serve control <<'J'
[{"calls": [{"name": "joybrush_describe"}]},
 {"calls": [{"name": "joybrush_layers", "args": {"lines": ["add Control"]}}]},
 {"text": "Done: the layer Control is there."}]
J
ask "Please put in a layer named Control"
wait_file "$W/finished" 120 || res "FAIL control: the run did not finish ($(ls "$W" | grep -c req_) requests seen)"
settle 6; shot control_chat
to_canvas || { shot no_canvas; res "FAIL setup: not back on the canvas after the control run"; exit 0; }
shot control_canvas

serve looked <<'J'
[{"calls": [{"name": "joybrush_describe"}]},
 {"holdFor": "person_done", "calls": [{"name": "joybrush_layers", "args": {"lines": ["add Looked"]}}]},
 {"text": "Done: the layer Looked is there."}]
J
ask "Please put in a layer named Looked"
wait_file "$W/person_done.waiting" 90 || res "FAIL looked: Joybot never sent his second request"
to_canvas || res "FAIL setup: not on the canvas mid-run (looked)"
settle 4; shot looked_only; touch "$W/person_done"
wait_file "$W/finished" 120 || res "FAIL looked: the run did not finish"
settle 6
# where + is now: the system bars are back once the chat has been open, so everything sits lower than at the start
rm -f /tmp/ui.xml; adb shell rm -f /sdcard/ui.xml; dump
PLUS_AT=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$PLUS" 0 | head -1); echo "+ is at: $PLUS_AT"
[ -n "$PLUS_AT" ] || { shot no_plus; res "FAIL setup: + not found before the guard run"; exit 0; }

serve guard <<'J'
[{"calls": [{"name": "joybrush_describe"}]},
 {"holdFor": "person_done", "calls": [{"name": "joybrush_layers", "args": {"lines": ["add Held"]}}]},
 {"calls": [{"name": "joybrush_describe"}]},
 {"calls": [{"name": "joybrush_layers", "args": {"lines": ["add Afterwards"]}}]},
 {"text": "Done: I read it again and added Afterwards."}]
J
ask "Please put in a layer named Held"
if wait_file "$W/person_done.waiting" 90; then
    to_canvas && tap $PLUS_AT && res "a person taps + while the answer is on its way" \
        || res "FAIL setup: could not tap + mid-run"
    settle 3; shot person_added_layer
else res "FAIL guard: Joybot never sent his second request"; fi
touch "$W/person_done"
wait_file "$W/finished" 120 || res "FAIL guard: the run did not finish ($(ls "$W" | grep -c req_) requests seen)"
settle 8; shot guard_canvas
adb logcat -d -s JoybotTool:I JoybotSay:I JoybotDone:I > "$OUT/joybot_lines.txt"
python3 - "$OUT" <<'PY' | tee -a "$R"
import glob, json, os, sys
out = sys.argv[1]
HELD = "drawing changed while i was working"
def answers(run):
    """What each of Joybot's tools answered, in order, as the app sent it back to the service."""
    reqs = sorted(glob.glob(os.path.join(out, run, "req_*.json")))
    if not reqs: return [], 0
    msgs = json.load(open(reqs[-1], encoding="utf-8"))["messages"]
    msgs = msgs[len(json.load(open(reqs[0], encoding="utf-8"))["messages"]):]      # this request's own, not the chat before it
    got = [m["content"] if isinstance(m.get("content"), str) else json.dumps(m.get("content")) for m in msgs if m.get("role") == "tool"]
    json.dump(got, open(os.path.join(out, run, "tool_answers.json"), "w"), indent=1)
    return got, len(reqs)
def check(ok, words, saw=""): print(("PASS " if ok else "FAIL ") + words + ("" if ok else "\n     saw: " + str(saw)[:400]))
def fine(t): return HELD not in t.lower() and "error" not in t.lower()
c, n = answers("control")
check(len(c) == 2 and all(fine(t) for t in c), "control: nobody touched it, both steps went through", (n, c))
k, n = answers("looked")
check(len(k) == 2 and all(fine(t) for t in k), "looked: the chat was closed mid-run but nothing touched, both steps went through", (n, k))
g, n = answers("guard")
check(len(g) == 4, "guard: all four steps answered", (n, g))
if len(g) == 4:
    check(fine(g[0]), "guard: the first read is answered", g[0])
    check(HELD in g[1].lower(), "guard: the step after the person's + is held", g[1])
    check(fine(g[2]), "guard: the re-read it asks for is answered", g[2])
    rows = lambda t: sum(1 for l in t.splitlines() if " shown, " in l)
    check(rows(g[2]) == rows(g[0]) + 1, "guard: the re-read shows the person's new layer (%d -> %d)" % (rows(g[0]), rows(g[2])), g[2])
    check("Held" not in g[2], "guard: the held layer was not added", g[2])
    check(fine(g[3]), "guard: after the re-read the next step goes through", g[3])
PY
echo "script done"
