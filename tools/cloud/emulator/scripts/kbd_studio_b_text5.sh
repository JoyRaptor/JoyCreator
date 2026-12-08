# Row 41 sideways on EXISTING titles. `input tap` twice is sometimes too slow to count as a double-tap, so try a
# tighter pair, then the other user route: hold the words (drawer opens), tap the words (keyboard).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
fast_dtap() { adb shell "input tap $1 $2 & sleep 0.12; input tap $1 $2; wait"; }
up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
for p in mid:214 low:395; do
    n=${p%:*}; y=${p#*:}
    open_project kbd-b-text-$n
    turned
    fast_dtap 1110 $y; settle 5; note_kbd row041_${n}_side_dtap
    if ! up; then
        open_project kbd-b-text-$n
        see row041_${n}_side_reopened
        hold 1110 $y 1000; settle 4; see row041_${n}_side_hold
        tap 1110 $y; settle 5; note_kbd row041_${n}_side_holdtap
    fi
    adb shell input text ZZ; settle 4; note_kbd row041_${n}_side_typed
    close_kbd; see row041_${n}_side_after
    rot 0
done
# low words, upright by hold then tap, then turn while typing
open_project kbd-b-text-low
hold 540 1455 1000; settle 4; see row041_low_up_hold
tap 540 1455; settle 5; note_kbd row041_low_up_holdtap
turned; settle 3; note_kbd row041_low_turned
adb shell input text TT; settle 4; note_kbd row041_low_turned_typed
finish_script
