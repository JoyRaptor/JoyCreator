# Rows 120-122 on the floating annotation toolbar. Its windows are not in a uiautomator dump, so the toolbar is
# tapped at points read from the pictures of the 1080x2220 phone.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
ann() {
    adb shell am force-stop "$PKG"; settle 2; key 3; settle 2
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
    tap 1064 1156; settle 4
    tap 624 1610; settle 4          # Enable Annotation
}

# 121 Project > the current project's name
ann
tap 601 1730; settle 3
tap 694 1813; settle 5
shot row121_dialog; list_ui row121
check row121 0
check row121b 1

# 120 Annotation Tools > layers
ann
tap 601 1831; settle 3; shot ann_tools_on
tap 824 1530; settle 4
shot row120_layers; list_ui row120_layers
ann
tap 601 1831; settle 3
tap 754 1530; settle 4
shot row120_pages; list_ui row120_pages

# 122 Annotation Tools > Text
ann
tap 601 1831; settle 3
tap 820 1666; settle 4
shot row122_after_tool; list_ui row122_tool
if [ -z "$(box_point)" ]; then tap 300 700; settle 5; shot row122_after_canvas; list_ui row122_canvas; fi
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tee "$OUT/row122_front.txt"
check row122
finish
