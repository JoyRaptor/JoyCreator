# AUD-live: 25 pieces on each of four lanes under a still picture, played in the editor as one mix and as before (a player for
# each piece): is anything silent, does it crash, how much memory does it take? Meant for phone2g (2 GB). What the phone's own
# mixer puts out is recorded (HearProofActivity, debug build) and measured (sound_sync.py hear). Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
PY="$HERE_LIB/sound_sync.py"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
python3 -c "import numpy" 2>/dev/null || pip3 install -q --break-system-packages numpy
DEV=/sdcard/Movies/sync; MADE=/tmp/sync
python3 "$PY" make "$MADE"; python3 "$PY" projects "$MADE" "$DEV"
through_intro; settle 2
adb shell am force-stop "$PKG"
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO
adb shell appops set "$PKG" PROJECT_MEDIA allow
adb shell mkdir -p "$DEV"
for f in still.png film30.mp4 wav.wav mp3.mp3 m4a.m4a music.mp3; do ADB_TIMEOUT=300 adb push "$MADE/$f" "$DEV/$f" >/dev/null; done
add_result "INFO memory of the phone: $(adb shell cat /proc/meminfo | head -2 | tr -s ' ' | tr '\n' ' '), the app's ceiling $(adb shell getprop dalvik.vm.heapgrowthlimit)/$(adb shell getprop dalvik.vm.heapsize)"
memory() { adb shell dumpsys meminfo "$PKG" | awk '/Java Heap:/{j=$3} /Native Heap:/{n=$3} /TOTAL/{if(!t)t=($2=="PSS:"?$3:$2)} END{printf "java %d MB, native %d MB, all %d MB", j/1024, n/1024, t/1024}'; }
# a small screen, as a cheap phone has: the emulator draws it in software, and that must not be what is measured
adb shell wm size 720x1280; adb shell wm density 280
for run in still4:true:play still4:false:play still4:true:cuts still4:true:scrub; do
    n=${run%%:*}; scene=${run##*:}; mix=${run#*:}; mix=${mix%:*}; pid="TEST-sync-$n"; label="$n $([ $mix = true ] && echo 'one mix' || echo 'as before'), $scene"
    adb push "$MADE/$n.json" "/data/local/tmp/$pid.json" >/dev/null; adb shell chmod 644 "/data/local/tmp/$pid.json"
    adb shell "run-as $PKG mkdir -p files/faditor/projects/$pid && run-as $PKG cp /data/local/tmp/$pid.json files/faditor/projects/$pid/project.json"
    adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.HearProofActivity" -e project_id "$pid" --el ms $([ $scene = scrub ] && echo 9000 || echo 15000) --ez one_mix $mix -e do $scene >/dev/null
    m=""
    for i in $(seq 1 40); do sleep 3; [ "$i" = 5 ] && adb shell top -H -b -q -d 2 -n 2 -m 45 > "$OUT/top_${n}_${mix}_$scene.txt"; [ "$i" = 6 ] && m=$(memory) && shot "live_${n}_${mix}_$scene"; adb logcat -d -s HEARPROOF:* | grep -q "HEARPROOF DONE\|FAIL" && break; done
    settle 3
    f="$OUT/log_${n}_${mix}_$scene.txt"; adb logcat -d > "$f"
    add_result "--- $label"
    add_result "INFO $(grep -oE 'LANES .*' "$f" | head -1); while it played: $m; outputs refused $(grep -c 'no more tracks available' "$f") times, crashes $(grep -c 'FATAL EXCEPTION' "$f")"
    grep -q "FATAL EXCEPTION" "$f" && add_result "FAIL $label: it crashed"
    adb pull "/sdcard/Android/data/$PKG/files/hearproof/$pid.pcm" "$OUT/h.pcm" >/dev/null || { add_result "FAIL $label: nothing was recorded"; continue; }
    python3 "$PY" hear "$OUT/h.pcm" "$MADE/$n.plan.json" 2>&1 | tee -a "$RESULT"
    ffmpeg -loglevel error -y -f s16le -ar 48000 -ac 1 -i "$OUT/h.pcm" "$OUT/${n}_${mix}_$scene.flac" && rm "$OUT/h.pcm"
    adb shell am force-stop "$PKG"
done
cp "$MADE/still4.plan.json" "$OUT/"
adb shell appops set "$PKG" PROJECT_MEDIA default
adb shell rm -rf "$DEV"
echo "==== all of it"; cat "$RESULT"
grep "one mix" -A 8 "$RESULT" | grep -q "^FAIL" && exit 1 || true
