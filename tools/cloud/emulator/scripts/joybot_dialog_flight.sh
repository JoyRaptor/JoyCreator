# BOT-5 12-04: Joybot's flight out of his button into a big pop-up (DialogFlight, behind the UI-DIALOGS kit's
# DialogJoybot.setFlight), on the kit's debug bench (DialogBenchActivity: a stand-in Studio screen whose pink orb, top
# right, is tagged joybot_button). For each big ask (delete, warning, error, export): a screen recording, shots through
# the flight, and his log (tag JoybotLife), which names the path, the approach, the length and how big he grew. The
# emulator draws a few frames a second, so the recording proves where he goes and that he lands, not how smooth it is.
adb logcat -c
for k in delete warn error export; do
    adb shell am force-stop "$PKG"
    adb shell screenrecord --time-limit 6 "/sdcard/fly_$k.mp4" & REC=$!
    sleep 1
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" >/dev/null
    sleep 0.9                                                   # the bench opens its pop-up 600 ms after it starts
    for s in 1 2 3 4; do shot "${k}_flight_$s"; done
    wait $REC 2>/dev/null
    adb pull "/sdcard/fly_$k.mp4" "$OUT/fly_$k.mp4" >/dev/null 2>&1 && echo "recording fly_$k.mp4 ($(stat -c %s "$OUT/fly_$k.mp4") bytes)"
    settle 2
    shot "${k}_landed"
done
adb shell am force-stop "$PKG"
adb logcat -d -s JoybotLife:V JoybotStage:V DialogBench:V AndroidRuntime:E > "$OUT/flight_log.txt" 2>/dev/null
echo "=== his log"; cat "$OUT/flight_log.txt"
grep -q "FATAL EXCEPTION" "$OUT/flight_log.txt" && { echo "RESULT crash"; exit 1; }
flights=$(grep -c "flight into a pop-up: \(path\|hop\)" "$OUT/flight_log.txt")
echo "RESULT $flights of 4 pop-ups flew from his button"
[ "$flights" -eq 4 ] || exit 1
exit 0
