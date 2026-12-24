# Work moved between places (MovePlacesBench): cut, copied and pasted between layers, onto hidden, locked, masked and clipped
# ones, half off the page, huge, into another drawing, for another app; Undo after changing layers; a loop with lines and paint.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench moves --el jb_start_ms 8000 >/dev/null
seen=""
for i in $(seq 1 400); do
    sleep 1
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    name="$(echo "$log" | grep -o 'movesShot [a-z_]*' | tail -1 | cut -d' ' -f2)"
    if [ -n "$name" ] && [ "$name" != "$seen" ]; then seen="$name"; shot "$name"; fi
    if echo "$log" | grep -q "moves TOTAL"; then break; fi
done
adb logcat -d -s JoyBrushPerf:I JoyBrushSelect:I > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
grep '"moves"' "$OUT/bench_log.txt"
grep -q "moves TOTAL failed=0" "$OUT/bench_log.txt"
