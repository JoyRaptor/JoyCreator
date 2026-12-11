# Rows 069 / 068 (classic Trash) and 084 (name a multi-clip project, with the Joy Creator folder chosen first).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 3
records() { fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Records" 4; settle 5; }
for n in 1 2; do
    records
    tap_text "Video options"; settle 3
    scroll_tap "=Delete" 6
    tap_text "Remove this recording"; settle 5
done
trash() {
    fresh_main --es open_overlay trash
    tap 1017 2100; settle 3
    shot trash_opts; list_ui trash_opts
    scroll_tap "Classic" 3
    settle 4
    shot trash_classic; list_ui trash_classic
}
trash
tap_text "Empty All" || tap_text "empty_all" || tap_text "btn_delete_all"; settle 3
check row069
trash
tap_text "checkbox" || tap_text "FadCam_Back"; settle 2
shot trash_sel; list_ui trash_sel
tap_text "btn_delete_selected" || tap_text "Delete Permanently" || tap_text "=Delete"; settle 3
check row068

# 84: recordings out of the way (the sheet probes them and this build has no x86 prober)
adb shell rm -r "/sdcard/Android/data/$PKG/files/FadCam"
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_one.mp4
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_two.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_one.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_two.mp4 >/dev/null
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
choose_folder
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
shot lobby
tap_text "=New" || tap_text "Start one"; settle 5
tap_text "Browse Device"; settle 6
shot picker
if ! has "joyclip_one"; then tap_text "Show roots"; settle 2; tap_text "=Downloads" || tap_text "Downloads"; settle 3; fi
dump; a=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "joyclip_one" 0)
[ -n "$a" ] && hold $a 1300; settle 2
tap_text "joyclip_two"; settle 2
tap_text "=Open" || tap_text "=Select"; settle 6
shot row084_dialog; list_ui row084
check row084
finish
