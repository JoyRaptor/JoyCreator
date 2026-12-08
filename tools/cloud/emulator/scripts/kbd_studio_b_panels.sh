# Rows 31 (bookmark editor), 37 (transcript search), 38 (Move: go to time), 35 (slide code); first look for row 39.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
for s in up side; do
    # row 38
    open_project kbd-b-main
    tool tool_move
    [ $s = side ] && turned
    see row038_${s}_open
    typing row038_$s; close_kbd
    rot 0
    # row 37
    open_project kbd-b-main
    tool tool_transcript
    [ $s = side ] && turned
    tap_text "transcript_search_btn"; settle 3; see row037_${s}_open
    typing row037_$s; close_kbd
    rot 0
    # row 35
    open_project kbd-b-slide
    settle 12
    dtap 540 700; settle 5
    [ $s = side ] && turned
    see row035_${s}_open
    typing row035_$s; close_kbd
    rot 0
done
# row 31
for s in up side; do
    open_project kbd-b-main
    tap 540 1505; settle 3
    tap_text "1 mark" || tap_text " mark"; settle 3
    [ $s = side ] && turned
    tap_text "Edit bookmark"; settle 4; see row031_${s}_popup
    typing row031_$s; close_kbd
    typing row031_${s}_lastbox -1; close_kbd
    rot 0
done
# row 39: how does a word open the Word Sync drawer?
open_project kbd-b-main
tool tool_transcript
hold 660 390 900; settle 4; see row039_hold
finish_script
