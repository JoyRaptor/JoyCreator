# Rows 120 (the pencil on a layer and on a page), 121 sideways and 122 again. The tools float over the Android
# Settings app this time, so the screen underneath can turn.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
ann() {
    adb shell am force-stop "$PKG"; settle 2; key 3; settle 2
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
    tap 1064 1156; settle 4
    tap 624 1610; settle 4          # Enable Annotation
}
# the overlay dialog: keyboard state and picture, and the window facts
probe() {
    note_kbd "${1}_open"
    check "$1"
    adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mInputMethodTarget" > "$OUT/focus_$1.txt"
}

# 120 layer, then page
ann; tap 601 1831; settle 3
tap 824 1530; settle 4
tap 985 1004; settle 5; shot row120_dialog; list_ui row120_dialog
NO_SIDE=1 probe row120
ann; tap 601 1831; settle 3
tap 754 1530; settle 4
tap 273 185; settle 5; shot row120b_dialog; list_ui row120b_dialog
NO_SIDE=1 probe row120b

# 122 again: tap the box several times, record which window has the touches and focus
ann; tap 601 1831; settle 3
tap 820 1666; settle 6
shot row122_open
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mInputMethodTarget" > "$OUT/focus_row122.txt"
adb shell dumpsys window windows | grep -E "Window #|ty=|mHasSurface" > "$OUT/windows_row122.txt"
for p in "540 1051" "540 950" "300 900"; do
    adb shell input tap $p; settle 3; note_kbd "row122_tap_$(echo $p | tr ' ' '_')"
done
adb shell input tap 1020 100; settle 3; shot row122_after_done
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" > "$OUT/front_after_done.txt"
adb logcat -d | grep -a "TextEditorActivity" > "$OUT/texteditor_log.txt"

# 121 and 120 sideways: over a screen that turns
adb shell am force-stop "$PKG"; settle 2
adb shell am start -a android.settings.SETTINGS >/dev/null; settle 4
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
tap 1064 1156; settle 4; tap 624 1610; settle 4
tap 601 1730; settle 3; tap 694 1813; settle 5
rot 1
shot row121_turned
typing row121_side
settle 3; shot row121_side_later
finish
