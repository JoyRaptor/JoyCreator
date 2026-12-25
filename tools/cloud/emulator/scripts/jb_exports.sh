# Editable lines sent out every way JoyBrush can (ExportsBench, `jb_bench exports`). The files come back in exports/;
# `python -B tools/exports_match_canvas.py <exports folder>` opens each with another program's reader and compares it with the canvas.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench exports --el jb_start_ms 8000 >/dev/null
seen=""
for i in $(seq 1 700); do
    sleep 1
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    name="$(echo "$log" | grep -o 'exportsShot [a-z_]*' | tail -1 | cut -d' ' -f2)"
    if [ -n "$name" ] && [ "$name" != "$seen" ]; then seen="$name"; shot "$name"; fi
    if echo "$log" | grep -q "exports TOTAL"; then break; fi
    if [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ]; then break; fi
done
adb logcat -d -s JoyBrushPerf:V JoyBrushLines:V JoyBrush:W > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
mkdir -p "$OUT/exports"
adb exec-out run-as "$PKG" tar -C cache/exports-bench -cf - . > "$OUT/exports.tar" && tar -xf "$OUT/exports.tar" -C "$OUT/exports" && rm "$OUT/exports.tar"
grep '"exports"\|exports TOTAL' "$OUT/bench_log.txt"
grep -q "exports TOTAL failed=0" "$OUT/bench_log.txt"
