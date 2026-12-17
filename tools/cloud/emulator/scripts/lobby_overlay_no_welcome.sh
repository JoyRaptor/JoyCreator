# EVD-i (12-17): the Lobby's Overlay pill goes straight to the floating recorder. It used to open FadCam's
# "Welcome Back!" box (continue the last screen drawing or start a new one) every first start with a saved
# drawing; now the last drawing just comes back, and New / Open project stay in the overlay's project list.
# Fail-first: on a build before EVD-i the second start logs "showing startup dialog" and the box is on screen.
# The overlay window is allowed with appops: fine on a throwaway emulator, never on a real phone.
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

through_intro
settle 4
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done

# A first start leaves a saved screen drawing behind (the case the box was for).
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 10
adb shell am stopservice -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 4
adb logcat -c

# The owner's path: the Capture room's Overlay pill.
adb shell am start -n "$PKG/com.fadcam.MainActivity" >/dev/null 2>&1; settle 5
found=0
for i in 1 2 3 4 5 6 7 8; do
    if [ "$(pill)" != "0" ]; then found=1; break; fi
    swipe 950 700 120 700 350; settle 3
done
if [ "$found" = "1" ]; then
    tap_text "lobby_hero_overlay" >/dev/null; settle 10
else
    say "INFO no Overlay pill found: starting the overlay the way the pill does"
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 10
fi
shot after_overlay_start
if [ "$(svc AnnotationService)" != "0" ]; then ok "the overlay is running"; else bad "the overlay did not start"; fi
if adb logcat -d 2>/dev/null | grep -q "Found existing project"; then
    ok "a saved screen drawing was there (the box's case)"
else
    say "INFO no saved screen drawing found on the second start: the box would not have shown on either build"
fi
if adb logcat -d 2>/dev/null | grep -q "showing startup dialog"; then bad "the Welcome Back box was shown"; else ok "no Welcome Back box"; fi
dump
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Welcome Back" | grep -qv '^0$'; then bad "Welcome Back is on screen"; else ok "no Welcome Back on screen"; fi
if adb logcat -d 2>/dev/null | grep -q "Loading the last project directly"; then ok "the last drawing loaded straight away"; else bad "the last drawing was not loaded directly"; fi

adb shell am stopservice -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then bad "a crash (logcat)"; else ok "no crash"; fi
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
echo "lobby_overlay_no_welcome: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
