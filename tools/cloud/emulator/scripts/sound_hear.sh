# AUD-late: is the PREVIEW in step, lanes against the film, and without holes after a cut? Plays three TEST projects in the editor
# and records what the phone's own mixer puts out (HearProofActivity, debug build); sound_sync.py hear measures it. Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
PY="$HERE_LIB/sound_sync.py"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
python3 -c "import numpy" 2>/dev/null || pip3 install -q --break-system-packages numpy
DEV=/sdcard/Movies/sync; MADE=/tmp/sync
python3 "$PY" make "$MADE"; python3 "$PY" projects "$MADE" "$DEV"
python3 "$PY" selftest "$MADE" > "$OUT/selftest.txt"; grep "^PASS\|^FAIL" "$OUT/selftest.txt"
grep -q "^FAIL" "$OUT/selftest.txt" && add_result "CHECK the measure itself: FAIL (selftest.txt)" || add_result "CHECK the measure itself: PASS"
through_intro; settle 2
adb shell am force-stop "$PKG"
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO
adb shell appops set "$PKG" PROJECT_MEDIA allow
adb shell mkdir -p "$DEV"
for f in film30.mp4 film60.mp4 filmvfr.mp4 wav.wav mp3.mp3 m4a.m4a music.mp3; do ADB_TIMEOUT=300 adb push "$MADE/$f" "$DEV/$f" >/dev/null; done

for n in ${HEAR_SET:-group cuts25 shuffled}; do
    pid="TEST-sync-$n"
    ms=$(python3 -c "import json;print(int(json.load(open('$MADE/$n.plan.json'))['ms']) + 4000)")
    adb push "$MADE/$n.json" "/data/local/tmp/$pid.json" >/dev/null; adb shell chmod 644 "/data/local/tmp/$pid.json"
    adb shell "run-as $PKG mkdir -p files/faditor/projects/$pid && run-as $PKG cp /data/local/tmp/$pid.json files/faditor/projects/$pid/project.json"
    for turn in 1 2; do
        adb logcat -c
        adb shell am start -n "$PKG/com.fadcam.ui.faditor.HearProofActivity" -e project_id "$pid" --el ms "$ms" >/dev/null
        for i in $(seq 1 60); do sleep 3; adb logcat -d -s HEARPROOF:* | grep -q "HEARPROOF DONE\|FAIL" && break; [ "$i" = 5 ] && shot "hear_${n}_$turn"; done
        settle 3
        adb logcat -d > "$OUT/log_hear_${n}_$turn.txt"
        adb logcat -d -s HEARPROOF:* | grep FAIL
        adb pull "/sdcard/Android/data/$PKG/files/hearproof/$pid.pcm" "$OUT/hear_${n}_$turn.pcm" >/dev/null || { add_result "FAIL $n: nothing was recorded"; continue; }
        echo "--- $n, play $turn"
        python3 "$PY" hear "$OUT/hear_${n}_$turn.pcm" "$MADE/$n.plan.json" 2>&1 | tee -a "$RESULT"
        ffmpeg -loglevel error -y -f s16le -ar 48000 -ac 1 -i "$OUT/hear_${n}_$turn.pcm" "$OUT/hear_${n}_$turn.flac" && rm "$OUT/hear_${n}_$turn.pcm"
        adb shell am force-stop "$PKG"
    done
    cp "$MADE/$n.plan.json" "$OUT/"
    adb shell "run-as $PKG rm -rf files/faditor/projects/$pid"
done
adb shell appops set "$PKG" PROJECT_MEDIA default
adb shell rm -rf "$DEV"
echo "==== all of it"; cat "$RESULT"
grep -q "^FAIL\|: FAIL" "$RESULT" && exit 1 || true
