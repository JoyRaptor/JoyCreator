# Rows 62 (rename an app shortcut) and 77 (video split size > custom).
# KBD-r 12-11: trimmed to the rows that reached their box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2

# 62
hub "Pin start, stop"
tap_text "Start Current" || tap 540 1000; settle 3
tap_text "Customize"; settle 3
shot row062_customize; list_ui customize
if [ -z "$(box_point)" ]; then tap_text "Rename" || tap_text "Name"; settle 3; shot row062_c2; list_ui customize2; fi
check row062

# 77: switch splitting on, then Change Split Size > Custom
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
finish
