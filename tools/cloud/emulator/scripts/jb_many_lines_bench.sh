# HandBench, jb_bench manyLines: 5,000 lines on one page: recoloured, rebrushed, undone, saved and deleted, with how long the screen stood still.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench manyLines --el jb_start_ms 8000 >/dev/null
seen=""
for i in $(seq 1 900); do
    sleep 1
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    name="$(echo "$log" | grep -o 'handShot [a-z_]*' | tail -1 | cut -d' ' -f2)"
    if [ -n "$name" ] && [ "$name" != "$seen" ]; then seen="$name"; shot "$name"; fi
    if echo "$log" | grep -q "manyLines TOTAL"; then break; fi
    if [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ]; then break; fi
done
adb logcat -d -s JoyBrushPerf:I JoyBrushLines:V JoyBrushSelect:I > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
grep '"manyLines"\|manyLines ' "$OUT/bench_log.txt"
grep -q "manyLines TOTAL failed=0" "$OUT/bench_log.txt"
