# Rows 061 remote password, 068 / 069 classic Trash, 079 / 081 background-playback timer.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 3
records() { fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Records" 4; settle 5; }

# 61 lock Remote Studio, then the password row
fresh_main --es open_overlay remote
for l in "Not now" "Got it"; do tap_text "$l" >/dev/null 2>&1 && settle 2; done
swipe 540 1600 540 600 400; settle 2; swipe 540 1600 540 600 400; settle 2
shot remote_bottom; list_ui remote_bottom
tap_text "remote_auth_toggle"; settle 4
shot remote_locked; list_ui remote_locked
swipe 540 1600 540 900 500; settle 2
shot remote_locked2; list_ui remote_locked2
scroll_tap "remote_auth_password_row" 4 || scroll_tap "Your own password" 3
shot row061_after_tap
check row061

# 79 Play in background on, then Playback timer > Custom
hub "Playback speed and quick"
tap_text "Play in background"; settle 3
shot bg_sheet; list_ui bg_sheet
tap_text "switch" || tap 1005 1782; settle 3
shot bg_on; list_ui bg_on
has "Mute playback" || { key 4; settle 2; }
tap_text "Playback timer"; settle 3
shot bg_timer; list_ui bg_timer
scroll_tap "Custom" 4
check row079
# 81 the same inside the player (background playback is now on)
records
tap_text "FadCam_Back" || tap 300 600
settle 6
for i in 1 2 3 4; do
    if has "exo_settings"; then tap_text "exo_settings"; settle 3; has "Playback timer" && break; fi
    tap 540 700; settle 1.5
done
shot inplayer_menu; list_ui inplayer_menu
tap_text "Playback timer"; settle 3
shot inplayer_timer; list_ui inplayer_timer
scroll_tap "Custom" 4
check row081

# 68 / 69 classic Trash: one recording goes there first
records
tap_text "Video options"; settle 3
scroll_tap "=Delete" 6
shot del_confirm
tap_text "Remove this recording" || tap_text "=Delete"; settle 5
shot deleted
trash() {
    fresh_main --es open_overlay trash
    shot recently; list_ui recently
    tap_text "More options" || tap_text "=More" || tap_text "options" || tap 1030 105; settle 3
    shot trash_opts; list_ui trash_opts
    scroll_tap "Classic" 4
    settle 4
    shot trash_classic; list_ui trash_classic
}
trash
tap_text "Empty All" || tap_text "empty_all" || tap_text "btn_delete_all"; settle 3
check row069
trash
tap_text "checkbox" || tap_text "FadCam_Back"; settle 2
shot trash_sel; list_ui trash_sel
tap_text "btn_delete_selected" || tap_text "Delete Permanently" || tap_text "=Delete"; settle 3
check row068
finish
