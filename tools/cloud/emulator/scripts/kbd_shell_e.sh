# Row 65: watch records > Rename (the watch screen, opened on this phone-sized emulator).
# KBD-r 12-11: trimmed to the row that reached its box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2

# 65 watch records > Rename
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/com.fadcam.ui.WatchMainActivity"; settle 8
shot watch; list_ui watch
for i in 1 2 3; do
    has "FadCam_Back" && break
    tap_text "Records" >/dev/null 2>&1 || swipe 900 1100 150 1100 300
    settle 3; shot "watch_$i"; list_ui "watch_$i"
done
dump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "FadCam_Back" 0)
tap_text "Video options" || { [ -n "$xy" ] && hold $xy 1300; }
settle 3
shot watch_menu; list_ui watch_menu
scroll_tap "Rename" 4
check row065
finish
