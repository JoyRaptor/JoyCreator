# Words and shapes (WordsBench): long, emoji, Arabic, Hebrew, mixed, several lines, tiny and huge; turned, sized, duplicated,
# another font, undo, redo, copied to another drawing; shapes from a dot to the page. The files it exports come back in
# exports/ and tools/svg_matches_png.py compares each SVG (drawn by a browser) with its PNG on the PC.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench words --ez jb_palm "${BENCH_PALM:-false}" --el jb_start_ms 8000 >/dev/null
for i in $(seq 1 240); do
    sleep 3
    [ "$i" = 14 ] && shot during
    if adb logcat -d -s JoyBrushPerf:I | grep -q "words TOTAL"; then break; fi
done
shot bench_end
adb logcat -d -s JoyBrushPerf:I > "$OUT/bench_log.txt"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
mkdir -p "$OUT/exports"
adb exec-out run-as "$PKG" tar -C cache/words-bench -cf - . > "$OUT/exports.tar" && tar -xf "$OUT/exports.tar" -C "$OUT/exports" && rm "$OUT/exports.tar"
ls -l "$OUT/exports" | head -80
grep '"words"' "$OUT/bench_log.txt"
grep -q "words TOTAL failed=0" "$OUT/bench_log.txt"
