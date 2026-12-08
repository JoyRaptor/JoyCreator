# Row 084 (name a multi-clip project) and a first walk round the floating annotation toolbar (its windows are not in
# a uiautomator dump, so it is walked by picture).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 1
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_one.mp4
adb shell cp /sdcard/seed.mp4 /sdcard/Download/joyclip_two.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_one.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/joyclip_two.mp4 >/dev/null

adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
tap_text "Start one" >/dev/null 2>&1 || tap_text "=New"; settle 4
shot new_sheet; list_ui new_sheet
# only now: with the picker switched on earlier the app asks for its folder first
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 2
tap_text "From videos" || tap_text "Choose videos" || tap_text "=Video" || tap_text "video"; settle 6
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
adb shell am force-stop "$PKG"; settle 2; key 3; settle 2
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
shot ann_start
tap 1064 1156; settle 4
shot ann_open
swipe 850 1500 850 800 600; settle 2; shot ann_s1
swipe 850 1500 850 800 600; settle 2; shot ann_s2
swipe 850 1500 850 800 600; settle 2; shot ann_s3
finish
