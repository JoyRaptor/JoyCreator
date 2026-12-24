#!/usr/bin/env bash
# KBD-r2 (12-24): rows 64 (torch timer > Custom > Seconds; needs a lamp) and 84 (name a project made from two videos).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell "screenrecord --time-limit 8 --size 640x360 /sdcard/seed.mp4" &
for i in 1 2 3 4; do swipe 540 1500 540 600 300; swipe 540 600 540 1500 300; done
wait
for n in one two; do
    adb shell cp /sdcard/seed.mp4 "/sdcard/Download/joyclip_$n.mp4"
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Download/joyclip_$n.mp4" >/dev/null
done

# 64: the timer row only answers while the lamp is on
hub "The flashlight, with patterns"
shot torch; list_ui torch
tap_text "torch_toggle" || tap_text "torch_button"; settle 3
shot torch_on; list_ui torch_on
scroll_tap "torch_timer_row" 3
shot torch_timer; list_ui torch_timer
scroll_tap "Custom" 5
shot torch_unit; list_ui torch_unit
tap_text "=Seconds" || tap_text "Seconds"; settle 3
check row064

# 84: a Joy Creator folder first (with the picker on, the app asks for it), then New project > Browse device > two videos
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
choose_folder
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
tap_text "Start one" >/dev/null 2>&1 || tap_text "=New"; settle 5
shot new_sheet; list_ui new_sheet
scroll_tap "Browse device" 5; settle 5
shot picker; list_ui picker
if ! has "joyclip_one"; then tap_text "Show roots"; settle 2; tap_text "=Downloads" || tap_text "Downloads"; settle 3; fi
shot picker2; list_ui picker2
dump; a=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "joyclip_one" 0)
[ -n "$a" ] && hold $a 1300; settle 2
tap_text "joyclip_two"; settle 2
shot picker_selected; list_ui picker_selected
tap_text "=Open" || tap_text "=Select"; settle 6
shot row084_dialog; list_ui row084
check row084
finish
