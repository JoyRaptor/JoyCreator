# Lines on a tiled board (12-24): copied, pasted, changed, undone and painted over look as on the board untiled (a throwaway engine).
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench tiledLines --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 >/dev/null
for i in $(seq 1 60); do
    sleep 3
    if adb logcat -d -s JoyBrushPerf:I | grep -q "tiledLines TOTAL"; then break; fi
done
adb logcat -d -s JoyBrushPerf:I > "$OUT/probe_log.txt"
cat "$OUT/probe_log.txt"
grep -q "tiledLines TOTAL.*failed=0 passed=true" "$OUT/probe_log.txt"
