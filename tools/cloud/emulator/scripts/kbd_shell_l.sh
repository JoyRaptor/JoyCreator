# Rows 055 (only projects, drawings and looks have Rename, so a blank Studio project is made first), 073 and 075.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro

# 75 Sensitivity > Set value
hub "when something moves"
scroll_tap "Sensitivity" 4
tap_text "Set value"; settle 3
check row075

# 73 switch splitting on (the switch is drawn at the right of the sheet), Change Split Size > Custom
hub "recording your screen"
scroll_tap "row_video_splitting"
tap 975 1795; settle 3
shot row073_on; list_ui row073_on
has "Change Split Size" || scroll_tap "row_video_splitting"
tap_text "Change Split Size"; settle 3
shot row073_sizes; list_ui row073_sizes
scroll_tap "Custom" 4
check row073

# 55
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 9
tap_text "Start one" || tap_text "=New"; settle 5
tap_text "Blank audio project"; settle 12
fresh_main --es open_overlay library
shot library
hold 280 450 1300; settle 4
shot row055_sheet
tap_text "=Rename" || tap_text "Rename"; settle 3
shot row055_after
check row055
finish
