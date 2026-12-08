# Rows 64 (torch timer), 65 (watch rename), 67 (Records options sheet, looked for), 84 (name a multi-clip project).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_one.mp4
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_two.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_one.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_two.mp4 >/dev/null

# 64 torch timer: the row only answers while the torch is on
hub "flashlight, with patterns"
list_ui torch; shot torch
tap_text "torch_toggle" || tap_text "torch_button"; settle 3
shot torch_on; list_ui torch_on
scroll_tap "torch_timer_row" 3
list_ui torch_timer; shot torch_timer
scroll_tap "Custom" 4
list_ui torch_unit; shot torch_unit
tap_text "Seconds" || tap_text "Minutes"; settle 3
check row064

# 65 watch records > Rename (the watch screen, opened on this phone-sized emulator)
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

# 84 Lobby > new project > pick two videos
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
shot lobby; list_ui lobby
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" ; settle 4
shot new_sheet; list_ui new_sheet
tap_text "New project from" || tap_text "video" ; settle 5
shot picker; list_ui picker
if ! has "joyclip_one"; then tap_text "Show roots"; settle 2; tap_text "=Downloads" || tap_text "Downloads"; settle 3; fi
shot picker2; list_ui picker2
dump; a=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "joyclip_one" 0)
[ -n "$a" ] && hold $a 1300; settle 2
tap_text "joyclip_two"; settle 2
shot picker_selected; list_ui picker_selected
tap_text "=Open" || tap_text "=OPEN" || tap_text "=Select"; settle 6
shot row084_dialog; list_ui row084
check row084
finish
