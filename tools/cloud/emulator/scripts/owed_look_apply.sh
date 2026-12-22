# W1-P017: save a look from one title, open another, the saved chip is seen and tapped onto it.
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
# THREE is yellow: the saved look is the box style (colour, outline, glow, shadow, plate), not the TitleScreen look
seed_project TEST-p017b "TEST p017b" "${three_titles/\"THREE\",\"colorInt\":-1/\"THREE\",\"colorInt\":-256}"
dtap() { adb shell "input tap $1 $2 & sleep 0.12; input tap $1 $2"; settle 4; tap_text "=Got it" >/dev/null 2>&1; settle 1; }
grip_down() { adb shell input swipe 540 ${1:-440} 540 1500 500; settle 4; }   # MORE sits lower once a look adds rows
open_studio TEST-p017b
dtap 540 1043; shot la_drawer_three
grip_down; shot la_more
listing la_more 90
for i in 1 2 3 4; do has "Save look" && break; swipe 540 1200 540 700 500; settle 2; done
if tap_text "Save look" >/dev/null 2>&1; then
    settle 3; adb shell input text qz; settle 20; shot la_typed
    if adb shell dumpsys input_method | grep -q "mInputShown=true"; then tap 946 1416; else tap 946 1974; fi; settle 8; shot la_saved
else fail "P017 no Save look button"; fi
open_studio TEST-p017b
dtap 540 738; shot la_drawer_two
grip_down
for i in 1 2 3 4; do has "Put on the look" && break; swipe 540 1200 540 700 500; settle 2; done
shot la_chip
listing la_chip 90
# a plain tap where the chip is drawn, nothing reading the screen in between: what a finger sees
frames() { adb shell dumpsys gfxinfo "$PKG" | grep -m1 "Total frames rendered" | tr -d '\r'; }
echo "before tap: $(frames)"; tap 253 625; settle 3; shot la_two_after; echo "3 s after: $(frames)"; settle 10; shot la_two_later; echo "13 s after: $(frames)"
tap 130 300; settle 3; shot la_two_poke; echo "after another tap: $(frames)"
tap 540 1520; settle 2; shot la_two_play; echo "after play: $(frames)"
echo "--- the file, 13 s after the tap"; project_json TEST-p017b | python3 -c "import json,sys; print([(o['text'], o['colorInt']) for o in json.load(sys.stdin)['timeline']['textOverlays']])"
open_studio TEST-p017b; shot la_two_reopened
echo "--- saved"; project_json TEST-p017b > "$OUT/p017_after.json"
python3 - "$OUT/p017_after.json" <<'PY'
import json, sys
t = {o["id"]: o for o in json.load(open(sys.argv[1]))["timeline"]["textOverlays"]}
skip = {"id", "text", "centerX", "centerY", "startMs", "endMs"}
a, b, c = ({k: v for k, v in t[i].items() if k not in skip} for i in ("TEST-t3", "TEST-t2", "TEST-t1"))
print("THREE", a); print("TWO", b)
print("VERDICT %s P017 the look went onto the second title" % ("PASS" if b.get("colorInt") == -256 else "FAIL"))
PY
