# RestBench, jb_bench rest: a page of handwriting with a hand resting on the glass, in Draw, Present and Kids, both hands, then every kind of brush.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench rest --el jb_start_ms 8000 >/dev/null
seen=""
for i in $(seq 1 1100); do
    sleep 1
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    name="$(echo "$log" | grep -o 'restShot [a-z_]*' | tail -1 | cut -d' ' -f2)"
    if [ -n "$name" ] && [ "$name" != "$seen" ]; then seen="$name"; shot "$name"; fi
    if echo "$log" | grep -q "rest TOTAL"; then break; fi
    if [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ]; then break; fi
done
adb logcat -d -s JoyBrushPerf:I > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
grep '"rest"\|rest TOTAL' "$OUT/bench_log.txt"
grep -q "rest TOTAL failed=0" "$OUT/bench_log.txt"
