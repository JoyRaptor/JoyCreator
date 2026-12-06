# FREE-1 (12-06): every ordinary door to the classic FadCam Records, Studio list and Trash now opens Joy Creator's
# Library / Recently deleted; the Library's own "Classic ..." rows still reach the old screens. (Sourced by run.sh.)
. "$HERE_LIB/lib_app.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
# MainActivity is not exported: the emulator shell is rooted, so fall back to su when plain am refuses.
main_start() {
    adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" 2>&1 | grep -q -i "error\|exception" \
        && adb shell su 0 am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null 2>&1
    return 0
}
# say <label>: what is on screen, in a few words, for the log
say() {
    dump "$1"
    echo "== $1: $(front)"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
}
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done

through_intro
shot lobby
say lobby

# 1. The recording-saved notification's door (navigate_to_tab 1): was the classic Records.
main_start --ei navigate_to_tab 1
settle 6
shot notification_door
say notification_door
key 4; settle 2

# 2. The Capture screen and its bottom bar.
main_start --ei navigate_to_tab 0
settle 8
for label in "Not now" "Allow" "While using the app" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
shot capture
say capture
tap_text "=Records" || echo "no Records item on the bar"
settle 5
shot bar_records
say bar_records
key 4; settle 3
shot back_to_capture
tap_text "=Studio" || echo "no Studio item on the bar"
settle 5
shot bar_studio
say bar_studio

# 3. The classic door still opens the old screen: Library options -> Classic Studio list.
tap_text "Sort, view and more" || echo "no options button"
settle 3
shot library_options
say library_options
tap_text "Classic Studio list" || echo "no Classic Studio list row"
settle 5
shot classic_studio_list
say classic_studio_list
key 4; settle 3

# 4. The home-screen shortcut's door (ACTION_SHOW_RECORDS on a fresh start).
adb shell am force-stop "$PKG"; settle 3
adb shell am start -a com.fadcam.ACTION_SHOW_RECORDS -n "$PKG/com.fadcam.MainActivity" 2>&1 | grep -q -i "error\|exception" \
    && adb shell su 0 am start -a com.fadcam.ACTION_SHOW_RECORDS -n "$PKG/com.fadcam.MainActivity" >/dev/null 2>&1
settle 9
shot shortcut_door
say shortcut_door

# 5. Settings -> Where recordings are saved -> Recently deleted: was the classic FadCam Trash.
adb shell am force-stop "$PKG"; settle 3
launch_app; settle 9
tap_text "Setup" || echo "no Setup"
settle 4
tap_text "Where recordings are saved" || { swipe 500 1500 500 700 400; settle 2; tap_text "Where recordings are saved"; }
settle 4
shot storage_settings
say storage_settings
tap_text "=Recently deleted" || echo "no Recently deleted row"
settle 5
shot storage_recently_deleted
say storage_recently_deleted
adb logcat -d -s FragmentNav:D | grep -i "replaced by the Library" | tail -10
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -20
echo "script done"
