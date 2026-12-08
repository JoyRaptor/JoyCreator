# Row 068: classic Trash, pick one card, Delete, type DELETE.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 3
fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Records" 4; settle 5
tap_text "Video options"; settle 3
scroll_tap "=Delete" 6
tap_text "Remove this recording"; settle 5
fresh_main --es open_overlay trash
tap 1017 2100; settle 3
scroll_tap "Classic" 3; settle 4
# a tap opens the player; holding the card selects it
hold 273 555 1200; settle 3
shot trash_held; list_ui trash_held
tap_text "btn_trash_delete_selected" || tap_text "=DELETE" || tap 520 2058; settle 3
shot row068_sheet
check row068
finish
