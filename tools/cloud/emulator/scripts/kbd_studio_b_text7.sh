# Row 41 sideways: the title is so small on screen that its middle is under the resize handles. Double-tap BETWEEN the
# handles (a quarter of the way in) and see whether typing starts.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
for p in mid:214 low:395; do
    n=${p%:*}; y=${p#*:}
    for gap in 0.12 0.2 0.05; do
        rot 0; open_project kbd-b-text-$n; turned
        adb shell "input tap 1045 $y & sleep $gap; input tap 1045 $y; wait"
        settle 5
        echo "dtap off-centre $n gap $gap: $(kbd_state)" >> "$OUT/real.txt"
        up && break
    done
    note_kbd row041_${n}_side_offcentre
    if up; then adb shell input text ZZ; settle 4; note_kbd row041_${n}_side_typed; close_kbd; see row041_${n}_side_after; fi
done
finish_script
