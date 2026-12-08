# Row 073 (splitting is switched on from Camera video: the switch on the Screen recording sheet does not save), then
# repeat opens of 075 and 062 to see how often their sheet fails to rise.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro

hub "Resolution, frame rate, bitrate"; scroll_tap "row_video_splitting"
tap 975 1795; settle 3; shot video_split_on
hub "recording your screen"
shot screenrec_before; scroll_tap "row_video_splitting"
shot row073_sheet
tap_text "Change Split Size"; settle 3
shot row073_sizes
scroll_tap "Custom" 4
check row073

again() {
    typing "${1}_a" || return 1
    close_kbd
    typing "${1}_b"
    close_kbd
}
for n in 1 2 3; do
    hub "when something moves"; scroll_tap "Sensitivity" 4; tap_text "Set value"; settle 3
    again "row075_$n"
    hub "Pin start, stop"; tap_text "Start Current"; settle 3; tap_text "Customize"; settle 3
    if [ -z "$(box_point)" ]; then tap_text "Rename" || tap_text "Name"; settle 3; fi
    again "row062_$n"
done
finish
