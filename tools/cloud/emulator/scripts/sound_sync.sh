# AUD-late: after any amount of cutting, is every sound of an export in step with its picture? TEST projects of the kinds
# people make, exported and measured to the millisecond (sound_sync.py says how). Here: plain, trimmed, a sound group,
# dissolves, mixed speeds; sound_sync_cuts.sh: 25 touching pieces on every lane. The emulator's video decoder loses the last
# frames of a piece and Media3 waits 20 s for them, so the 120 shuffled pieces and the twenty-minute film in 200 pieces are
# for a real phone (tools/phone-queue/entries/sound_sync_any.ps1). Debug build. Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SET="${SYNC_SET:-}"
PY="$HERE_LIB/sound_sync.py"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
python3 -c "import numpy" 2>/dev/null || pip3 install -q --break-system-packages numpy
DEV=/sdcard/Movies/sync; MADE=/tmp/sync
time python3 "$PY" make "$MADE" $SET
python3 "$PY" projects "$MADE" "$DEV" $SET
NAMES="${SYNC_ONLY:-plain trimmed group blends speeds}"
[ -n "$SET" ] || python3 "$PY" selftest "$MADE" | tee "$OUT/selftest.txt"
grep -q "^FAIL" "$OUT/selftest.txt" 2>/dev/null && add_result "CHECK the measure itself: FAIL (selftest.txt)" || add_result "CHECK the measure itself: PASS"
through_intro; settle 2
adb shell am force-stop "$PKG"
adb shell mkdir -p "$DEV"
for f in film30.mp4 film60.mp4 filmvfr.mp4 long.mp4 wav.wav mp3.mp3 m4a.m4a music.mp3; do
    [ -f "$MADE/$f" ] && ADB_TIMEOUT=300 adb push "$MADE/$f" "$DEV/$f" >/dev/null
done
adb shell ls -l "$DEV"

for n in $NAMES; do
    pid="TEST-sync-$n"; end=""; made=""
    adb push "$MADE/$n.json" "/data/local/tmp/$pid.json" >/dev/null; adb shell chmod 644 "/data/local/tmp/$pid.json"
    adb shell "run-as $PKG mkdir -p files/faditor/projects/$pid && run-as $PKG cp /data/local/tmp/$pid.json files/faditor/projects/$pid/project.json"
    old=$(adb logcat -d -s ExportService:* | grep -E "Export completed|Export failed|Export cancelled" | tail -1)   # logcat -c does not always clear
    adb logcat -c
    adb shell touch /sdcard/Movies/sync/mark
    began=$(date +%s)
    settle 6   # the screen that started the last export closes itself a moment after it: a start in that moment is lost
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "$pid" --ez keep_awake true >/dev/null
    for i in $(seq 1 "${SYNC_TURNS:-150}"); do
        sleep 4
        end=$(adb logcat -d -s ExportService:* | grep -E "Export completed|Export failed|Export cancelled" | tail -1)
        [ "$end" = "$old" ] && end=""
        [ -n "$end" ] && break
    done
    adb logcat -d > "$OUT/log_$n.txt"
    grep -E "OnTimeEncoders|EncoderDelay" "$OUT/log_$n.txt" | grep -v GL_SAMPLE | head -2 | cut -c1-160
    # the newest film anywhere the app may put one (/sdcard is a link: without the last / find looks at the link only)
    made=$(adb shell "find /sdcard/ /data/data/$PKG/files /data/data/$PKG/cache -name '*.mp4' -newer /sdcard/Movies/sync/mark -size +4k 2>/dev/null" | tr -d '\r' | grep -v "/sync/" | grep -v chunk | tail -1)
    if [ -z "$made" ]; then add_result "FAIL $n: no film came out ($end)"; continue; fi
    adb shell "cp '$made' /data/local/tmp/out.mp4; chmod 644 /data/local/tmp/out.mp4"
    ADB_TIMEOUT=300 adb pull /data/local/tmp/out.mp4 "$OUT/$n.mp4" >/dev/null
    echo "--- $n, exported in $(( $(date +%s) - began )) s ($made)"
    python3 "$PY" measure "$OUT/$n.mp4" "$MADE/$n.plan.json" 2>&1 | tee -a "$RESULT"
    cp "$MADE/$n.plan.json" "$OUT/"
    adb shell "rm -f '$made' /data/local/tmp/out.mp4; run-as $PKG rm -rf files/faditor/projects/$pid"
done
adb shell rm -rf "$DEV"
echo "==== all of it"; cat "$RESULT"
grep -q "^FAIL\|: FAIL" "$RESULT" && exit 1 || true
