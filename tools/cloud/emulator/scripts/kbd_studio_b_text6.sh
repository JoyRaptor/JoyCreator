# Row 41 sideways on existing titles: hold the words then tap them, and several timings of double-tap. The phone is
# turned AFTER the editor is on screen each time (a fresh start comes up upright even with the rotation set).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
fresh_side() { rot 0; open_project "$1"; turned; }
for p in mid:214 low:395; do
    n=${p%:*}; y=${p#*:}
    fresh_side kbd-b-text-$n
    hold 1110 $y 1000; settle 4; see row041_${n}_side_hold
    tap 1110 $y; settle 5; note_kbd row041_${n}_side_holdtap
    if up; then adb shell input text ZZ; settle 4; note_kbd row041_${n}_side_typed; close_kbd; fi
    for gap in 0.05 0.12 0.2; do
        fresh_side kbd-b-text-$n
        adb shell "input tap 1110 $y & sleep $gap; input tap 1110 $y; wait"
        settle 4; echo "dtap $n gap $gap: $(kbd_state)" >> "$OUT/real.txt"
        if up; then note_kbd row041_${n}_side_dtap; close_kbd; break; fi
    done
    see row041_${n}_side_dtap_end
done
# the same pair of timings upright, as the comparison
rot 0
for gap in 0.05 0.12 0.2; do
    open_project kbd-b-text-mid
    adb shell "input tap 540 878 & sleep $gap; input tap 540 878; wait"
    settle 4; echo "dtap upright gap $gap: $(kbd_state)" >> "$OUT/real.txt"
done
see row041_mid_up_dtap_last
finish_script
