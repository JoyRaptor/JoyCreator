# Row 41: on-picture text. A title in the middle and one low on the picture: double-tap the words (the user's way to
# type), upright; then the same sideways. Also: a NEW title from the Text tool.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
dtap() { adb shell "input tap $1 $2; input tap $1 $2"; }
open_project kbd-b-text-mid
see mid_open
dtap 540 878; settle 5; note_kbd row041_mid_up
adb shell input text XYZ; settle 3; note_kbd row041_mid_up_typed
open_project kbd-b-text-low
see low_open
dtap 540 1455; settle 5; note_kbd row041_low_up
adb shell input text XYZ; settle 3; note_kbd row041_low_up_typed
close_kbd; see low_kbd_closed
# sideways
rot 1
open_project kbd-b-text-mid
see mid_side_open
open_project kbd-b-text-low
see low_side_open
rot 0
# a new title from the Text tool
open_project kbd-b-main
see main_now
tap_text "tool_text" || tap_text "=Text"; settle 6; note_kbd row041_new_up
finish_script
