# CAP-OVL (12-16): the floating screen-recording overlay (AnnotationService) starts from the Lobby's Capture room,
# and its record button starts a take with no classic Capture home open (that home's broadcast receiver used to be
# the only thing that started one).
# Fail-first: on a build without the pill every line FAILs; the record line also FAILed before EXTRA_START_HERE.
# The overlay window and the screen-capture consent are allowed with appops: fine on a throwaway emulator, never
# on a real phone. A phone still has to show the system's own overlay page and capture prompt.
. "$HERE_LIB/lib_app.sh"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1" | tee -a "$OUT/result.txt"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1" | tee -a "$OUT/result.txt"; }
say() { echo "$*" | tee -a "$OUT/result.txt"; }
svc() { adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -c "$1"; }
pill() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "lobby_hero_overlay"; }
for p in RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell appops set "$PKG" PROJECT_MEDIA allow

through_intro
settle 4
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot lobby_first
first=$(pill)
# Turn the dial (a sideways drag on the hero) until the pill shows: it belongs to the Capture room only.
found=0
for i in 1 2 3 4 5 6 7 8; do
    if [ "$(pill)" != "0" ]; then found=1; break; fi
    swipe 950 700 120 700 350; settle 3
done
shot lobby_capture_room
if [ "$found" = "1" ]; then ok "the Overlay pill shows in the Capture room"; else bad "no Overlay pill in any room"; fi
python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "lobby_hero" | tee -a "$OUT/result.txt"
if [ "$first" = "0" ] && [ "$found" = "1" ]; then ok "the pill was not on the first room shown (not Capture)"; fi

if [ "$found" = "1" ]; then
    tap_text "lobby_hero_overlay" >/dev/null; settle 8
    shot after_start
    if [ "$(svc AnnotationService)" != "0" ]; then ok "tapping the pill started the overlay service"; else bad "the overlay service is not running after the tap"; fi
    dump
    if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "overlay is on" | grep -qv '^0$'; then ok "the pill says the overlay is on"; else bad "the pill's description did not change to on"; fi
else
    # No pill (an older build): start the overlay the way the app does, so the record check below still runs.
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 8
fi

# The record button in the overlay, with no classic Capture home anywhere (tab 0 is the new Capture screen).
# The emulator has no video encoder for the take (MediaCodec 0x80001001), so the verdict is the recorder's own
# start line: the take was handed to ScreenRecordingService, exactly once.
key KEYCODE_HOME; settle 3
adb shell input tap 1064 1155; settle 3
shot helper_open
adb shell input tap 597 1410; settle 14
shot helper_after_record
if adb logcat -d 2>/dev/null | grep -q "Starting recording from overlay"; then say "INFO the tap reached the helper's start handler"; fi
starts=$(adb logcat -d 2>/dev/null | grep -c "handleStartRecording: Starting screen recording")
say "INFO recorder start lines: $starts"
if [ "$starts" = "1" ]; then ok "the overlay's record button started one take with no classic home open"; else bad "the overlay's record button started $starts takes (want 1)"; fi
adb shell am startservice -n "$PKG/com.fadcam.fadrec.services.ScreenRecordingService" -a com.fadcam.ACTION_STOP_SCREEN_RECORDING >/dev/null 2>&1; settle 8

if [ "$found" = "1" ]; then

    # Back to the lobby: a second tap puts the overlay away.
    adb shell am start -n "$PKG/com.fadcam.MainActivity" >/dev/null 2>&1; settle 5
    for i in 1 2 3 4 5 6 7 8; do [ "$(pill)" != "0" ] && break; swipe 950 700 120 700 350; settle 3; done
    tap_text "lobby_hero_overlay" >/dev/null; settle 6
    shot after_stop
    if [ "$(svc AnnotationService)" = "0" ]; then ok "a second tap stopped the overlay"; else bad "the overlay service is still running after the second tap"; fi
else
    adb shell am stopservice -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1
fi
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then bad "a crash (logcat)"; else ok "no crash"; fi
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
adb shell appops set "$PKG" PROJECT_MEDIA default
echo "lobby_overlay_pill: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
