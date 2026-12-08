# FREE-1 / UI-1 (12-08): every screen this pass touches, BEFORE (on joy-creator) and AFTER (on the branch).
#   A. the camera preview's sleeping mascot on the Capture screen (FadCam's, replaced by Joybot) and a tap on it
#   B. Settings > Appearance (the mascot's "Eye colour" and "Header logo" rows go)
#   C. Library item sheet on a recording: Save to gallery, Open in Studio
#   D. the classic doors that stay on purpose: Library options > Classic Records / Classic Studio list,
#      Recently deleted > Classic trash
#   E. the Capture screen's Screen tab Menu switch with the overlay permission taken away
#   F. a translated screen (German, from Appearance > Language), last because it changes every label
# (Sourced by run.sh.)
. "$HERE_LIB/lib_app.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
main_start() {
    adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" 2>&1 | grep -q -i "error\|exception" \
        && adb shell su 0 am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null 2>&1
    return 0
}
say() { dump "$1"; echo "== $1: $(front)"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done

# A recording for the classic Records list and the Library: a short screen recording, filed as a camera take.
adb shell screenrecord --time-limit 3 /sdcard/free1_take.mp4 >/dev/null 2>&1
REC="/sdcard/Android/data/$PKG/files/FadCam/Camera"
through_intro
adb shell mkdir -p "$REC"
adb shell cp /sdcard/free1_take.mp4 "$REC/FadCam_20261208_120000.mp4"
adb shell ls -la "$REC"
shot lobby

echo "== A. Capture screen, camera preview resting"
main_start --ei navigate_to_tab 0
settle 8
for label in "Not now" "Allow" "While using the app" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
settle 4
shot capture_rest_1
settle 5
shot capture_rest_2
say capture_rest 40
adb logcat -d -s JoybotLife:I | tail -8
tap_text "cardPreview" || tap_text "preview_area" || echo "no preview card"
settle 1
shot capture_tap_0_5s
settle 1
shot capture_tap_1_5s
settle 3
shot capture_tap_4s
adb logcat -d -s JoybotLife:I | tail -8
tap_text "cardPreview" >/dev/null 2>&1
settle 2
shot capture_closed_2s
settle 4
shot capture_closed_6s

echo "== B. Settings > Appearance"
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
tap_text "Setup" || echo "no Setup"; settle 4
tap_text "=Appearance" || { swipe 500 1500 500 700 400; settle 2; tap_text "Appearance"; } || echo "no Appearance row"
settle 4
shot appearance
say appearance

echo "== C. Library item sheet on the recording"
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
main_start --es open_overlay library
settle 6
tap_text "=Recordings" >/dev/null 2>&1; settle 4
shot library_recordings
say library_recordings
hold_text "FadCam_2026" || hold_text "free1" || hold 270 640 1300
settle 4
shot library_sheet
say library_sheet
tap_text "Save to gallery" && { settle 5; shot library_saved; adb shell "ls -la /sdcard/Download/FadCam /sdcard/Download/JoyCreator /sdcard/Movies 2>/dev/null | tail -8"; }
key 4; settle 2
hold_text "FadCam_2026" || hold 270 640 1300
settle 4
tap_text "Open in Studio" && { settle 10; shot open_in_studio; say open_in_studio 25; }

echo "== D. the classic doors kept on purpose"
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
main_start --es open_overlay library
settle 6
tap_text "Sort, view and more" || echo "no options button"; settle 3
shot library_options
tap_text "Classic Records" || echo "no Classic Records row"; settle 6
shot classic_records
say classic_records
key 4; settle 3
main_start --es open_overlay library
settle 6
tap_text "Sort, view and more" >/dev/null 2>&1; settle 3
tap_text "Classic Studio list" || echo "no Classic Studio list row"; settle 6
shot classic_studio_list
say classic_studio_list
key 4; settle 3
main_start --es open_overlay trash
settle 6
shot recently_deleted
say recently_deleted
tap_text "Classic trash" || echo "no Classic trash row"; settle 6
shot classic_trash
say classic_trash

echo "== E. Menu switch with the overlay permission taken away"
adb shell am force-stop "$PKG"; settle 2
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
main_start --ei navigate_to_tab 0
settle 8
tap_text "=Screen" || echo "no Screen tab"; settle 4
shot screen_tab
say screen_tab 45
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
key 3; settle 3
main_start --ei navigate_to_tab 0
settle 6
shot screen_tab_revoked
say screen_tab_revoked 45

echo "== F. German"
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
tap_text "Setup" >/dev/null 2>&1; settle 4
tap_text "=Appearance" >/dev/null 2>&1 || { swipe 500 1500 500 700 400; settle 2; tap_text "Appearance"; }
settle 4
tap_text "=Language" || echo "no Language row"; settle 3
tap_text "Deutsch" || echo "no German"; settle 3
tap_text "Apply" >/dev/null 2>&1 || tap_text "OK" >/dev/null 2>&1; settle 8
shot german_after_pick
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 10
shot german_lobby
say german_lobby
main_start --es open_overlay settings
settle 6
shot german_settings
main_start --es open_overlay library
settle 6
shot german_library
main_start --ei navigate_to_tab 0
settle 8
shot german_capture
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -20
echo "script done"
