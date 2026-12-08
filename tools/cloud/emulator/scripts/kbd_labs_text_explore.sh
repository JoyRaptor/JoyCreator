# Explore TextLab and VisLab: what uiautomator can read on each.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
settle 18
shot textlab; tap 540 300; settle 2; list_ui textlab 80
tap_text "More:" >/dev/null 2>&1; settle 4; shot textlab_more; list_ui textlab_more 40
adb shell am force-stop "$PKG"; settle 3
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --ez vislab_still true >/dev/null
settle 20
shot vislab; list_ui vislab 80
tap_text "Open the editor" >/dev/null 2>&1; settle 5; shot vislab_editor; list_ui vislab_editor 120
finish
