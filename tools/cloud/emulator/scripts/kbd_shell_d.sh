# Rows 60, 66, 70: rename a recording, the delete-all sheet in Records, reset settings (type-DELETE sheets).
# KBD-r 12-11: trimmed to the rows that reached their box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 4

records() {
    fresh_main --es open_overlay library
    tap_text "Sort, view and more"; settle 2
    scroll_tap "Classic Records" 4
    settle 5
}
# 60 rename recording
records
list_ui records; shot records
tap_text "Video options"; settle 3
list_ui rec_menu; shot rec_menu
scroll_tap "Rename" 5
check row060
# 66 delete all from the Records side sheet
records
tap_text "action_more_options" || tap_text "More options"; settle 3
list_ui rec_side; shot rec_side
scroll_tap "row_delete_all" 4
check row066
# 70 reset settings
hub "Export, import or reset"
list_ui backup; shot backup
scroll_tap "Reset" 4
check row070
finish
