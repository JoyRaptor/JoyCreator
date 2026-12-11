# Rows 121 and 120 sideways: the tools float over the Android Settings app (which turns); each box is opened upright,
# then the phone is turned and the box tapped.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
ann() {
    rot 0
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -a android.settings.SETTINGS >/dev/null; settle 4
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
    tap_text "=Continue"; settle 3
    tap 1064 1156; settle 4
    tap 624 1610; settle 4
}
side() {
    shot "${1}_up_open"
    close_kbd
    rot 1
    shot "${1}_turned"
    typing "${1}_side"
    settle 3; shot "${1}_side_later"
    close_kbd
}
ann; tap 601 1730; settle 3; tap 694 1813; settle 5
side row121
ann; tap 601 1831; settle 3; tap 824 1530; settle 4; tap 985 1004; settle 5
side row120
finish
