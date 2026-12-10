# REM-overlay (12-10): the screen-recorder helper overlay (AnnotationService, started the way the app starts it) and its webcam bubble.
# Named capture_* so the emulated camera is on. Run on the OLD build for the BEFORE shots and to see each assertion FAIL, then on the branch.
# The overlay window and the screen-capture consent are allowed with appops: fine on a throwaway emulator, never on a real phone.
# Checks (PASS/FAIL/LOOK lines in result.txt):
#   the helper bar shows; its start tile no longer carries the old text ("Ready to capture screen") but the shared record button
#   tapping the start tile starts a take: the stop tile and the pause tile appear
#   the pause tile stays and works (Resume afterwards); the stop tile stops the take (the start tile is back)
#   the webcam bubble's camera icons draw (Front / the back lens) in place of the lens number button
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3 4; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
tap_id() { dump "$1"; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$2" 0 | while read -r x y; do adb shell input tap "$x" "$y"; echo "tap '$2' at $x,$y"; done; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell appops set "$PKG" PROJECT_MEDIA allow

through_intro
settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 6
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
# Start the helper the way the app does (a foreground service start); a rooted shell may start the non-exported service.
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" >/dev/null 2>&1; settle 8
shot helper_arrow
# The helper starts as an arrow on the right edge (60% down); a tap opens the bar.
adb shell input tap 1064 1155; settle 3
shot helper_idle
dump helper_idle
if has helper_idle "btnRecordingCollapsed"; then say "PASS the helper bar shows its start tile"; else say "FAIL no helper start tile (helper_idle.png; the overlay did not show or the screen reader cannot see it)"; fi
if has helper_idle "Ready to capture screen"; then say "FAIL the start tile still wears the old green 'Ready to capture screen' text"; else say "PASS the start tile has the shared record button, not the old text"; fi
say "LOOK the start tile draws Joybot punched out of a circle (the shared record button): read helper_idle.png"

# A take: tap the start tile.
tap_id helper_idle "btnRecordingCollapsed"; settle 10
shot helper_recording
dump helper_recording
if has_soon helper_recording "btnStartStopRec"; then say "PASS a take started: the stop tile shows"; else say "FAIL no stop tile after tapping start (helper_recording.png)"; fi
if has helper_recording "btnPauseResumeRec"; then say "PASS the pause tile stays"; else say "FAIL no pause tile"; fi
if has helper_recording "Ready to capture screen"; then say "FAIL the old start text is back"; else say "PASS no old start text while recording"; fi
say "LOOK the stop tile draws the shared button in its recording look (red glow): read helper_recording.png"
tap_id helper_recording "btnPauseResumeRec"; settle 3
shot helper_paused
if has_soon helper_paused "Resume"; then say "PASS pause works (the tile now says Resume)"; else say "FAIL pause did not change the tile (helper_paused.png)"; fi
tap_id helper_paused "btnStartStopRec"; settle 8
shot helper_stopped
if has_soon helper_stopped "btnRecordingCollapsed"; then say "PASS stop ends the take (the start tile is back)"; else say "FAIL the start tile did not come back (helper_stopped.png)"; fi

# The webcam bubble.
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.FloatingWebcamService" >/dev/null 2>&1; settle 8
shot bubble
dump bubble
tap_id bubble "webcamCard" >/dev/null 2>&1; settle 2
shot bubble_controls
dump bubble_controls
if has bubble_controls "=Front lens"; then say "PASS the bubble shows the shared camera icons (Front lens)"; else say "FAIL no shared camera icons on the bubble (bubble_controls.png)"; fi
if has bubble_controls "btnWebcamLens"; then say "FAIL the old lens-number button is still there"; else say "PASS the old lens-number button is gone"; fi
if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
adb shell appops set "$PKG" PROJECT_MEDIA default
