# A very slow service: nothing for a long time, then an answer; and one that never answers. A person must see that he is still
# working, be able to stop him, and in the end get the answer or plain words. Pictures at 20 s and 60 s.
. "$HERE_LIB/lib_joybot.sh"
Q="Please describe a rainy street for me in a few words"
through_intro; settle 3; point_at "$LOCAL_AI"
serve slow <<'J'
[{"delay": 50, "text": "Wet neon and umbrellas."}]
J
ask "$Q"; settle 20; shot slow_20s; vdump; cp /tmp/ui.xml "$OUT/ui_slow.xml"
T="$(said 60)"; echo "$T" | grep -q "Wet neon" && res "PASS slow: the late answer arrived: $T" || res "FAIL slow: $T"
shot slow_done
serve never <<'J'
[{"delay": 400, "text": "Too late."}]
J
S=$(date +%s); ask "$Q"; settle 60; shot never_60s
T="$(said 200)"; W2=$(( $(date +%s) - S )); shot never_end
echo "$T" | grep -qiE "exception|timeout|timed out|java|HTTP|^Thinking" && res "FAIL never ($W2 s): not plain words: $T" || res "LOOK never ($W2 s): $T"
serve stop <<'J'
[{"delay": 60, "text": "Not wanted."}, {"text": "Fresh answer."}]
J
ask "$Q"; settle 10; tap_text "=Stop" >/dev/null 2>&1 || tap_text "Stop" >/dev/null 2>&1; settle 4; shot stopped; vdump; cp /tmp/ui.xml "$OUT/ui_stopped.xml"
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/stopped_controls.txt"
grep -q '"Send"' /tmp/ui.xml && res "PASS stop: Send is back after Stop" || res "LOOK stop: no Send button in the dump"
grep -q "Stopped\." /tmp/ui.xml && ! grep -q "Thinking" /tmp/ui.xml && res "PASS stop: he says Stopped, and no bubble still says Thinking" || res "FAIL stop: a bubble still says Thinking"
settle 60; vdump; grep -q "Not wanted" /tmp/ui.xml && res "FAIL stop: the stopped answer came anyway" || res "PASS stop: the stopped answer stayed away"
shot after_stop
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done"
