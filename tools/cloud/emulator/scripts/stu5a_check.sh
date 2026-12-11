# STU-5a (emulator dry run of the Note 9 queue check): preview timing and the text block after a drag trim.
#  timing: the debug door's Stu5aSeed "timing" project (2x clip -600 ms dissolve- 0.5x clip -dissolve- clip | looped clip |
#          clip with a text). Play from 0 with the PreviewTiming trace on; stu5a_check.py timing reads blend opens, the
#          first playing tick of each clip, and jumps of the playhead against the wall clock.
#  trim:   Stu5aSeed "trim" project (green A 5 s | red B 5 s, text at 6-8 s). Select A, drag its right edge ~1 s left.
#          The text block (purple) must keep 1 s after B's start on screen at once (1f53ecd19), not stay where it was.
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PY="$HERE_LIB/stu5a_check.py"
through_intro
settle 2

# ── timing ────────────────────────────────────────────────────────────────────────────────────────────────────
adb shell am force-stop "$PKG"; settle 2
adb logcat -c
adb shell am start -n "$DOOR" -e room studio --es seed_stu5a TEST_stu5a_timing --es seed_shape timing >/dev/null
settle 14
adb logcat -d -s StudioTestSeed:I | tail -5
PID_T=$(adb logcat -d -s StudioTestSeed:I | grep -o 'project=[^ ]*' | tail -1 | cut -d= -f2)
adb shell "run-as $PKG cat files/faditor/projects/$PID_T/project.json" > "$OUT/timing_project_open.json" 2>&1
for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
settle 2
shot timing_open
dump timing_open
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80
adb logcat -c
tap_text "btn_play_pause" || echo "no Play button"
settle 16
shot timing_end
adb logcat -d -v epoch -s PreviewTiming:I > "$OUT/timing_log.txt"
adb logcat -d -v epoch > "$OUT/timing_full_logcat.txt"
dump timing_end
adb shell "run-as $PKG cat files/faditor/projects/$PID_T/project.json" > "$OUT/timing_project_end.json" 2>&1
python3 "$PY" timing "$OUT/timing_log.txt" | tee "$OUT/timing_result.txt"
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in" | head -5

# ── trim ──────────────────────────────────────────────────────────────────────────────────────────────────────
adb shell am force-stop "$PKG"; settle 2
adb logcat -c
adb shell am start -n "$DOOR" -e room studio --es seed_stu5a TEST_stu5a_trim --es seed_shape trim >/dev/null
settle 14
adb logcat -d -s StudioTestSeed:I | tail -3
for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
settle 2
dump trim_open
TL=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("editor_timeline_view"):
        print(*re.findall(r"\d+", n.get("bounds")))
        break
PY
)
echo "timeline box: $TL"
[ -n "$TL" ] || { echo "FAIL trim: no editor_timeline_view in the dump"; shot trim_no_timeline; exit 0; }
read -r X0 Y0 X1 Y1 <<<"$TL"
shot trim_open
G0=$(python3 "$PY" geom "$(ls -t "$OUT"/*_trim_open.png | head -1)" "$X0" "$Y0" "$X1" "$Y1")
echo "geom open: $G0"
# tap the middle of the green clip to select it
read -r SY GL GR <<<"$(echo "$G0" | python3 -c 'import json,sys; d=json.load(sys.stdin); g=d.get("green"); print(d["stripY"], g[0] if g else -1, g[1] if g else -1)')"
[ "$GL" -ge 0 ] || { echo "FAIL trim: green clip not found in the timeline"; exit 0; }
tap $(( (GL + GR) / 2 )) "$SY"; settle 3
dump trim_selected
shot trim_selected
read -r X0 Y0 X1 Y1 <<<"$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("editor_timeline_view"):
        print(*re.findall(r"\d+", n.get("bounds")))
        break
PY
)"
G1=$(python3 "$PY" geom "$(ls -t "$OUT"/*_trim_selected.png | head -1)" "$X0" "$Y0" "$X1" "$Y1")
echo "geom selected: $G1"
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
PLAN=$(python3 "$PY" plan "$G1" "$DEN")
echo "plan: $PLAN"
read -r SX SY DX <<<"$PLAN"
[ "$SX" -ge 0 ] || { echo "FAIL trim: no drag plan (clip A, clip B or the text block not found)"; exit 0; }
swipe "$SX" "$SY" $(( SX - DX )) "$SY" 900
settle 0.3
shot trim_after
dump trim_after
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "moved|layer|shorter" | head -5
G2=$(python3 "$PY" geom "$(ls -t "$OUT"/*_trim_after.png | head -1)" "$X0" "$Y0" "$X1" "$Y1")
echo "geom after: $G2"
python3 "$PY" verdict "$G1" "$G2" "$DEN" | tee "$OUT/trim_result.txt"
settle 2
shot trim_settled
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in|RippleAnswer" | head -8
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project TEST_stu5a_timing >/dev/null; settle 3
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project TEST_stu5a_trim >/dev/null; settle 3
adb logcat -d -s StudioTestSeed:I | tail -4
echo "script done"
