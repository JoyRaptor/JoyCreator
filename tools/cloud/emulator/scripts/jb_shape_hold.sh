# ShapeHoldBench (JB-2.11b): hold still at the end of a stroke and it becomes a clean shape; then the same thing as a film.
bench() {
    adb logcat -G 4M; adb logcat -c
    adb shell am force-stop "$PKG"
    adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench "$1" --el jb_start_ms 8000 >/dev/null
}
finished() {   # finished <shape|film> <seconds>
    for i in $(seq 1 "$2"); do
        sleep 1
        if adb logcat -d -s JoyBrushPerf:I | grep -q "$1 TOTAL"; then return 0; fi
        if [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ]; then return 1; fi
    done
    return 1
}
bench shape
finished shape 480
adb logcat -d -s JoyBrushPerf:I JoyBrushShape:V JoyBrushPage:V JoyBrushSave:V JoyBrushCanvas:V JoyBrushMedia:V AndroidRuntime:E > "$OUT/bench_log.txt"
shot shape_bench_end
bench shapefilm
sleep 7
ADB_TIMEOUT=150 adb shell screenrecord --bit-rate 8000000 --time-limit 120 /sdcard/shape.mp4 & REC=$!
finished film 130
adb shell pkill -INT screenrecord; sleep 3; wait $REC 2>/dev/null
ADB_TIMEOUT=120 adb pull /sdcard/shape.mp4 "$OUT/shape_hold.mp4" >/dev/null 2>&1 && echo "film $(stat -c %s "$OUT/shape_hold.mp4") bytes"
adb logcat -d -s JoyBrushPerf:I JoyBrushShape:V AndroidRuntime:E > "$OUT/film_log.txt"
grep '"shape"\|shape TOTAL\|settled\|FATAL' "$OUT/bench_log.txt"
grep -q "shape TOTAL failed=0" "$OUT/bench_log.txt"
