# Merging and flattening leave the picture as it was, for every blend mode; lines under blend modes, masks and clips
# (MergeLookProbe, a throwaway engine, never a drawing). The software GPU does the same maths as a phone's.
adb logcat -G 4M
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench mergeLook >/dev/null
for i in $(seq 1 500); do
    sleep 3
    if adb logcat -d -s JoyBrushPerf:I | grep -q "mergeLook TOTAL"; then break; fi
done
shot probe_end
adb logcat -d -s JoyBrushPerf:I > "$OUT/probe_log.txt"
grep '"passed":false' "$OUT/probe_log.txt" | cut -c1-260
grep "mergeLook TOTAL" "$OUT/probe_log.txt"
grep -q "mergeLook TOTAL.*passed=true" "$OUT/probe_log.txt"
