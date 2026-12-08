# Row 28 sideways: the number box opened upright, then the phone turned (the number itself is covered sideways).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_project kbd-b-main
hold 540 680; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "=50%"; settle 4
turned
see row028_side_popup
typing row028_side
finish_script
