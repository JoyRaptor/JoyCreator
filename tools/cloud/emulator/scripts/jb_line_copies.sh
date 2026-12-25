# LineCopiesBench, jb_bench lineCopies: the eight faults of the second selection hunt played out and photographed.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench lineCopies --el jb_start_ms 8000 >/dev/null
seen=""
for i in $(seq 1 700); do
    sleep 1
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    name="$(echo "$log" | grep -o 'copiesShot [a-z_]*' | tail -1 | cut -d' ' -f2)"
    if [ -n "$name" ] && [ "$name" != "$seen" ]; then seen="$name"; shot "$name"; fi
    if echo "$log" | grep -q "copies TOTAL"; then break; fi
    if [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ]; then break; fi
done
adb logcat -d -s JoyBrushPerf:V JoyBrushLines:V JoyBrush:W > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
grep '"copies"\|copies TOTAL' "$OUT/bench_log.txt"
grep -q "copies TOTAL failed=0" "$OUT/bench_log.txt"
