# Rows missed the first time: 055 library rename, 062 shortcut rename, 063 watermark text, 075 Motion Lab value,
# 077 / 073 split size, 071 dual camera margin.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2

# 55 hold a library card (the lobby behind also has these names, so a fixed point on the first card)
fresh_main --es open_overlay library
hold 280 450 1300; settle 4
shot row055_sheet; list_ui item_sheet
tap_text "=Rename" || tap_text "Rename"; settle 3
shot row055_after
check row055

# 62
hub "Pin start, stop"
tap_text "Start Current" || tap 540 1000; settle 3
tap_text "Customize"; settle 3
shot row062_customize; list_ui customize
if [ -z "$(box_point)" ]; then tap_text "Rename" || tap_text "Name"; settle 3; shot row062_c2; list_ui customize2; fi
check row062

# 63
hub "branding stamped"
shot watermark; list_ui watermark
scroll_tap "custom_text" 6 || scroll_tap "Custom text" 6 || scroll_tap "Custom Text" 6
shot row063_after_tap; list_ui watermark2
check row063

# 75
hub "when something moves"
shot motion; list_ui motion
scroll_tap "row_motion_sensitivity" 6 || scroll_tap "Sensitivity" 4
shot motion_sens; list_ui motion_sens
if [ -z "$(box_point)" ]; then scroll_tap "Custom" 4 || scroll_tap "Set value" 3; list_ui motion_sens2; shot motion_sens2; fi
check row075

# 77 and 73: switch splitting on, then Change Split Size > Custom
split() {
    scroll_tap "row_video_splitting"
    tap_text "switch" || tap 1005 1782; settle 3
    shot "${1}_on"; list_ui "${1}_on"
    has "Change Split Size" || { scroll_tap "row_video_splitting"; }
    tap_text "Change Split Size"; settle 3
    shot "${1}_sizes"; list_ui "${1}_sizes"
    scroll_tap "Custom" 4
    check "$1"
}
hub "Resolution, frame rate, bitrate"; split row077
hub "recording your screen"; split row073

# 71 the row shows only while the camera is Dual
hub "Resolution, frame rate, bitrate"
scroll_tap "row_camera_type"
list_ui cameras; shot cameras
tap_text "Dual"; settle 4
shot cam_after; list_ui cam_after
scroll_tap "row_dual_camera_settings" 3
shot dual; list_ui dual
scroll_tap "row_pip_margin" 5
check row071
finish
