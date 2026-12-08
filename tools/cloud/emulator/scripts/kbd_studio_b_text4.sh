# Row 41 sideways, the other ways in: a second double-tap on the selected words; the Text tool then a tap on the words;
# a new title from the Text tool; and turning the phone while already typing.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
for p in mid:214 low:395; do
    n=${p%:*}; y=${p#*:}
    open_project kbd-b-text-$n
    turned
    dtap 1110 $y; settle 3
    dtap 1110 $y; settle 5; note_kbd row041_${n}_side_dtap2
    if ! adb shell dumpsys input_method | grep -q 'mInputShown=true'; then
        tool tool_text; settle 2; note_kbd row041_${n}_side_texttool
        if ! adb shell dumpsys input_method | grep -q 'mInputShown=true'; then
            tap 1110 $y; settle 4; note_kbd row041_${n}_side_tapwords
        fi
    fi
    adb shell input text ZZ; settle 4; note_kbd row041_${n}_side_typed
    close_kbd
    rot 0
done
# a new title, sideways
open_project kbd-b-main
turned
tool tool_text; settle 3; note_kbd row041_new_side
close_kbd
rot 0
# start typing upright, then turn
open_project kbd-b-text-low
dtap 540 1455; settle 5; note_kbd row041_low_before_turn
turned; settle 3; note_kbd row041_low_turned_while_typing
finish_script
