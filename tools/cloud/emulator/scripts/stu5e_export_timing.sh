# STU-5e: does an export get slower with more text and picture layers? (the one-pass GPU stage is worth building only
# if it does). One TEST clip exported three times, with 0, 3 and 6 layers, through the debug-only ExportDebugActivity
# (the editor's own export path: a project snapshot handed to ExportService). Seconds come from ExportService's own
# "Export started" and "Export completed" log lines. On the emulator this proves only the flow; the Note 9 queue
# script (tools/phone-queue-scripts/stu5e_export_timing.ps1) gives the real numbers. Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS="${STU_CLIP_SECS:-4}"   # short: the emulator's software encoder took 400 s for 20 s with 3 layers
DUR=$((SECS * 1000))

through_intro; settle 2
shot lobby
adb shell am force-stop "$PKG"
make_clip "$SECS" 640x360
for n in 0 3 6; do
    seed_project "TEST-stu5e-$n" "TEST stu5e export $n layers" "$DUR" "$n" none "TEST_stu5e_${n}layers"
done

# epoch seconds of the first log line matching $1 in the given file
at() { grep -m1 -E "$2" "$1" | awk '{print $1}'; }

for n in 0 3 6; do
    name="export-${n}layers"
    adb logcat -c
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "TEST-stu5e-$n" --ez keep_awake true >/dev/null
    settle 5; shot "${name}_running"
    end=""
    for i in $(seq 1 150); do
        adb logcat -d -v epoch -s ExportService:* > /tmp/exp.txt
        end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
        [ -n "$end" ] && break
        sleep 4
    done
    adb logcat -d -v epoch > "$OUT/${name}_logcat.txt"
    grep -E "ExportService|ExportManager|ExportDebug" "$OUT/${name}_logcat.txt" | tail -150 > "$OUT/${name}_export_lines.txt"
    shot "${name}_after"
    t0=$(at "$OUT/${name}_logcat.txt" "Export started")
    t1=$(at "$OUT/${name}_logcat.txt" "Export completed")
    if [ -z "$end" ]; then add_result "FAIL $name: no end of export within 10 min"; continue; fi
    if ! echo "$end" | grep -q "completed"; then add_result "FAIL $name: $end"; continue; fi
    if [ -z "$t0" ] || [ -z "$t1" ]; then add_result "FAIL $name: no start or end line in the log"; continue; fi
    python3 -c "
s = $t1 - $t0
print('PASS $name %.1fs %.2fx (clip ${SECS} s, emulator: flow only, timings meaningless)' % (s, $SECS / s if s > 0 else 0))" | tee -a "$RESULT"
    # the debug activity stays on top until about 15 s after the export; the next start must not land on it
    for i in $(seq 1 30); do
        adb shell dumpsys activity activities | grep -q "ExportDebugActivity" || break
        sleep 2
    done
    adb shell dumpsys activity activities | grep -q "ExportDebugActivity" && { echo "debug activity still up: force-stop"; adb shell am force-stop "$PKG"; settle 3; }
    # the file this export wrote: its name from the export's own log (the app names it, not the project)
    grep -oE "TRACE_COMMIT .* \([0-9]+ bytes\)|Exported into the Joy Creator folder: .*" "$OUT/${name}_logcat.txt" | sed -E 's/^TRACE_COMMIT //; s/ \([0-9]+ bytes\)$//; s/^Exported into the Joy Creator folder: //; s#.*/##' | grep -E "^(TEST|JoyCreator_[0-9]{8}_[0-9]{6})" >> "$OUT/export_names.txt"
done

# the export traces (per-part timing) the app wrote during these exports
adb shell "ls /sdcard/Android/data/$PKG/files/faditor_export_errors/ 2>/dev/null" | tail -5 > "$OUT/traces.txt"

for n in 0 3 6; do remove_project "TEST-stu5e-$n"; done
sort -u "$OUT/export_names.txt" 2>/dev/null | while read -r f; do
    [ -n "$f" ] || continue
    adb shell "find /sdcard/ /storage/ -name '$f' -type f 2>/dev/null" | tr -d '\r' | sort -u | while read -r g; do
        [ -n "$g" ] && { echo "removing export $g"; adb shell rm -f "'$g'"; }
    done
done
adb shell rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png
adb shell "run-as $PKG ls files/faditor/projects" > "$OUT/projects_after.txt"
grep -q TEST-stu5e "$OUT/projects_after.txt" && add_result "FAIL cleanup: a TEST-stu5e project is still there" || add_result "PASS cleanup"
key 3
cat "$RESULT"
echo "script done"
