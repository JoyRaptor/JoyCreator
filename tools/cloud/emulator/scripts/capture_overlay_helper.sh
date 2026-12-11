# REM-overlay (12-10): the screen-recorder helper overlay (AnnotationService, started the way the app starts it) and its webcam bubble.
# Named capture_* so the emulated camera is on. Run on the OLD build for the BEFORE shots, then on the branch.
# The overlay windows are NOT in the screen reader's dump, so the taps are by coordinates read from the shots (1080x2220 phone profile)
# and the verdicts are the recorder service running (dumpsys) plus shots read by eye (LOOK lines).
# The overlay window and the screen-capture consent are allowed with appops: fine on a throwaway emulator, never on a real phone.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
svc() { adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -c "$1"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell appops set "$PKG" PROJECT_MEDIA allow

through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 6
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
# The helper, started the way the app does (a foreground service start; a rooted shell may start the non-exported service).
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 8
shot helper_arrow
# It starts as an arrow on the right edge, 60% down; a tap opens the bar.
adb shell input tap 1064 1155; settle 3
shot helper_open_idle
say "LOOK the bar's record control: the shared record button (Joybot punched out of a circle), not a green 'Ready to capture screen' tile: helper_open_idle.png"
# Tap the record control (centre of the round button in the open bar).
adb shell input tap 597 1410; settle 12
shot helper_after_start
# The take itself needs the system's screen-capture consent screen, which the emulator does not pass: the verdict is that the tap
# reached the helper's start handler (its log line), the same line the old green tile logs.
if adb logcat -d 2>/dev/null | grep -q "Starting recording from overlay"; then say "PASS tapping the shared record button reaches the helper's start handler (its log line)"; else say "FAIL the tap on the record control did not reach the start handler (helper_after_start.png)"; fi
adb shell input tap 1064 1155; settle 3
shot helper_open_recording
say "LOOK the bar while recording: the stop control in the shared button's recording look, and the pause tile: helper_open_recording.png"
adb shell am startservice -n "$PKG/com.fadcam.fadrec.services.ScreenRecordingService" -a com.fadcam.ACTION_STOP_SCREEN_RECORDING >/dev/null 2>&1; settle 8
shot helper_after_stop
if [ "$(svc ScreenRecordingService)" = "0" ]; then say "PASS the take stopped"; else say "LOOK the recorder service is still listed after stop (helper_after_stop.png)"; fi

# The webcam bubble: its camera icons (the shared lens row).
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.FloatingWebcamService" >/dev/null 2>&1; settle 8
shot bubble
adb shell input tap 190 410; settle 2
shot bubble_controls
say "LOOK the bubble's controls show the shared camera icons (Front lit, 1x back) in place of the lens-number button: bubble_controls.png"
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
adb shell appops set "$PKG" PROJECT_MEDIA default
