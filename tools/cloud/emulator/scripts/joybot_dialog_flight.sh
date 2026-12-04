# BOT-5 12-04: Joybot's flight out of his button into a big pop-up (DialogFlight, behind the UI-DIALOGS kit's
# DialogJoybot.setFlight), on the kit's debug bench (DialogBenchActivity: a stand-in Studio screen whose pink orb, top
# right, is marked as his button with JoybotOpen.markButton, as each room marks his, which also opens his flight
# pictures ahead; the pop-up comes 600 ms after the screen). For each big ask (delete, warning, error, export): a
# screen recording, a shot once he has landed, and his log (tag JoybotLife), which names the path, the approach, the length and how big he grew. The
# emulator draws a few frames a second, so the recording proves where he goes and that he lands, not how smooth it is.
adb logcat -c
# A cold start of the app takes the emulator about 6 s (run 47410895505's 6 s recordings ended before the pop-up), and a
# screenshot taken during the flight stalls it, so: one long recording per pop-up, a shot only once he has landed.
for k in delete warn error export; do
    adb shell am force-stop "$PKG"
    adb shell screenrecord --time-limit 16 "/sdcard/fly_$k.mp4" & REC=$!
    sleep 1
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" >/dev/null
    wait $REC 2>/dev/null
    adb pull "/sdcard/fly_$k.mp4" "$OUT/fly_$k.mp4" >/dev/null 2>&1 && echo "recording fly_$k.mp4 ($(stat -c %s "$OUT/fly_$k.mp4") bytes)"
    shot "${k}_landed"
done
adb shell am force-stop "$PKG"
adb logcat -d -s JoybotLife:V JoybotStage:V DialogBench:V AndroidRuntime:E > "$OUT/flight_log.txt" 2>/dev/null
echo "=== his log"; cat "$OUT/flight_log.txt"
grep -q "FATAL EXCEPTION" "$OUT/flight_log.txt" && { echo "RESULT crash"; exit 1; }
flights=$(grep -c "flight into a pop-up: \(path\|hop\)" "$OUT/flight_log.txt")
pops=$(grep -c "pops in instead" "$OUT/flight_log.txt")
ahead=$(grep -c "flight pictures opened ahead" "$OUT/flight_log.txt")
echo "pictures opened ahead of the pop-up: $ahead of 4 (each run starts the app cold)"
echo "RESULT $flights of 4 pop-ups flew from his button ($pops popped in instead)"
[ "$flights" -eq 4 ] || exit 1
exit 0
