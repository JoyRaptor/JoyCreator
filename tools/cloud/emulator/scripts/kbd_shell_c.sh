# Rows 78-83: the player settings numbers (Settings > Video player) and the same three inside the player.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2
P="Playback speed and quick"

# 78 hide-controls delay
hub "$P"
list_ui player; shot player
scroll_tap "row_controller_timeout"
list_ui p_ctrl
scroll_tap "Custom" 3
check row078
# 79 background timer (needs background playback on)
hub "$P"
scroll_tap "row_background_playback_timer"
list_ui p_bg1; shot p_bg1
if ! has "Custom"; then
    key 4; settle 2
    scroll_tap "row_background_playback"
    list_ui p_bg2; shot p_bg2
    tap_text "Switch" || tap_text "Enable"; settle 2; key 4; settle 2
    scroll_tap "row_background_playback_timer"
    list_ui p_bg3; shot p_bg3
fi
scroll_tap "Custom" 3
check row079
# 80 seek amount
hub "$P"
scroll_tap "row_seek_amount"
list_ui p_seek
scroll_tap "Custom" 3
check row080

# In the player: open a recording from Library > Classic Records
open_player() {
    fresh_main --es open_overlay library
    tap_text "Sort, view and more"; settle 2
    scroll_tap "Classic Records" 4
    settle 5
    list_ui records
    tap_text "FadCam_Back" || tap 300 600
    settle 6
    shot player_open
    list_ui player_open
}
# the gear lives in the player's controls, which hide by themselves: tap the picture, then the gear
player_menu() {
    local i
    for i in 1 2 3 4; do
        if has "exo_settings"; then tap_text "exo_settings"; settle 3; has "row_" || has "Seek" && return 0; fi
        tap 540 700; settle 1.5
    done
    shot no_gear; list_ui no_gear
    return 1
}
item() { scroll_tap "$1" 5; }

open_player
player_menu
list_ui menu; shot menu
item "Hide controls" || item "Auto-hide" || item "Controls"
list_ui in_ctrl; shot in_ctrl
scroll_tap "Custom" 4
check row082
open_player
player_menu
item "Seek"
list_ui in_seek; shot in_seek
scroll_tap "Custom" 4
check row083
open_player
player_menu
item "Background timer" || item "timer"
list_ui in_bg; shot in_bg
if ! has "Custom"; then
    key 4; settle 2; player_menu
    item "=Background Playback" || item "Background"
    list_ui in_bg2; shot in_bg2
    tap_text "Switch" || tap_text "Enable"; settle 2; key 4; settle 2
    player_menu; item "Background timer" || item "timer"
    list_ui in_bg3; shot in_bg3
fi
scroll_tap "Custom" 4
check row081
finish
