# Row 39 (Word Sync: edit the word) and row 37 sideways (transcript search).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
# row 39 upright: hold a word in the transcript, let go
open_project kbd-b-main
tool tool_transcript
hold 735 390 900; settle 5; see row039_up_drawer
typing row039_up; close_kbd
turned
see row039_side_drawer
typing row039_side; close_kbd
rot 0
# row 37 sideways: first open the search while already sideways
open_project kbd-b-main
turned
tool tool_transcript; settle 2; see row037_side_panel
tap_text "transcript_search_btn"; settle 3; see row037_side_tapped
if [ -z "$(box_point)" ]; then
    # the search button is covered: open it upright, then turn the phone
    rot 0
    open_project kbd-b-main
    tool tool_transcript
    tap_text "transcript_search_btn"; settle 3
    turned
    see row037_side_turned_after
fi
typing row037_side; close_kbd
rot 0
finish_script
