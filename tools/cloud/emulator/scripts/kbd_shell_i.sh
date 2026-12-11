# Rows 79 and 81: Play in background on, then Playback timer > Custom, in Settings and inside the player.
# KBD-r 12-11: trimmed to the rows that reached their box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 3
records() { fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Records" 4; settle 5; }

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
finish
