# Layers put in another order while someone paints (PaintReorderBench): refused with the pen down, and at the lift the paint
# stays on its own layer, for an ink line, plain paint and a wash still wet. A fresh unsaved drawing.
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench paintReorder --el jb_start_ms 8000 >/dev/null
for i in $(seq 1 100); do
    sleep 3
    if adb logcat -d -s JoyBrushPerf:I | grep -q "paintReorder TOTAL"; then break; fi
done
shot bench_end
adb logcat -d -s JoyBrushPerf:I > "$OUT/bench_log.txt"
grep '"paintReorder"' "$OUT/bench_log.txt"
grep -q "paintReorder TOTAL failed=0" "$OUT/bench_log.txt"
