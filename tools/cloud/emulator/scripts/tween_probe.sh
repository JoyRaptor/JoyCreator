# TWEEN-LIVE tween probe on the emulator (a throwaway engine, never a drawing): the in-between on screen and in export,
# loop reuse, a second in-between kept, stop frees, and the in-between equals a real edit. Same launch as
# tasks/joybrush/ui-scripts/run_native_probe.py tweenProbe. The emulator's software GPU is not the Note 9's: a pass
# here finds logic faults; the exact-pixel proof still goes to the Note 9.
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench tweenProbe \
    --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 >/dev/null
for i in $(seq 1 60); do
    sleep 3
    if adb logcat -d -s JoyBrushPerf:I | grep -q "done"; then break; fi
done
shot probe_end
adb logcat -d -s JoyBrushPerf:I > "$OUT/probe_log.txt"
cat "$OUT/probe_log.txt"
grep -q '"passed":true' "$OUT/probe_log.txt"
