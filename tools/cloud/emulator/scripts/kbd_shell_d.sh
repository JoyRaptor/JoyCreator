# Rows 59-61, 64-70: Remote Studio battery and password, rename a recording, torch timer, watch rename, and the
# type-DELETE sheets (Records, Trash, reset settings).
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

# 61 remote password
fresh_main --es open_overlay remote
for l in "Not now" "Got it" "Continue" "Allow"; do tap_text "$l" >/dev/null 2>&1 && settle 2; done
list_ui remote; shot remote
scroll_tap "remote_auth_enable_row" 12
list_ui remote_auth; shot remote_auth
if has "remote_auth_password_row"; then tap_text "remote_auth_password_row"; settle 3; else scroll_tap "remote_auth_password_row" 3; fi
check row061
close_kbd
# 59 battery info
fresh_main --es open_overlay remote
scroll_tap "battery_row" 8
list_ui battery; shot battery
if [ -z "$(box_point)" ]; then swipe 540 1800 540 700 500; settle 2; fi
if [ -z "$(box_point)" ]; then swipe 540 1800 540 700 500; settle 2; list_ui battery2; shot battery2; fi
check row059 0
check row059b 1

# 68, 69 Trash (classic): put one recording in it first
records
tap_text "Video options"; settle 3
scroll_tap "=Delete" 6 || scroll_tap "Trash" 4
list_ui del; shot del
tap_text "=Delete" || tap_text "Move to Trash" || tap_text "=Yes"; settle 5
trash() {
    fresh_main --es open_overlay trash
    list_ui recently; shot recently
    tap_text "=More" || tap_text "options"; settle 3
    list_ui trash_opts; shot trash_opts
    scroll_tap "Classic" 4
    settle 4
    list_ui trash_classic; shot trash_classic
}
trash
tap_text "Empty All" || tap_text "empty_all" || tap_text "btn_delete_all"; settle 3
check row069
trash
tap_text "checkbox" || tap_text "FadCam"; settle 2
list_ui trash_sel; shot trash_sel
tap_text "Delete Permanently" || tap_text "delete_selected" || tap_text "=Delete"; settle 3
check row068
finish
