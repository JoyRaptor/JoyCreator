# Row 084 again (no recordings seeded: the emulator build has no x86 video prober, and the new-project sheet probes
# every recording it lists), then a second walk round the annotation toolbar.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell "screenrecord --time-limit 8 --size 640x360 /sdcard/seed.mp4" &
for i in 1 2 3 4; do swipe 540 1500 540 600 300; swipe 540 600 540 1500 300; done
wait
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_one.mp4
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_two.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_one.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_two.mp4 >/dev/null

adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
shot lobby
tap_text "=New" || tap_text "Start one"; settle 5
shot new_sheet; list_ui new_sheet
# only now: with the picker switched on earlier the app asks for its folder first
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 2
tap_text "Browse" || tap_text "From device" || tap_text "gallery" || tap_text "Import" || tap_text "video"; settle 6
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

adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
ann() {
    adb shell am force-stop "$PKG"; settle 2; key 3; settle 2
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
    tap 1064 1156; settle 4
}
ann
tap 624 1610; settle 4; shot ann_enabled
tap 601 1730; settle 3; shot ann_project
ann
tap 601 1831; settle 3; shot ann_tools
swipe 850 1700 850 700 700; settle 2; shot ann_tools_s1
finish
