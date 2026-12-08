# Row 41 sideways: double-tap between the handles opens the text drawer; then tap the words to type.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
for p in mid:1045:214 low:1065:390; do
    IFS=: read -r n x y <<< "$p"
    for gap in 0.12 0.2 0.05; do
        rot 0; open_project kbd-b-text-$n; turned
        adb shell "input tap $x $y & sleep $gap; input tap $x $y; wait"
        settle 5
        dump
        python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Auto width" | grep -qv '^0$' && break
    done
    see row041_${n}_side_drawer
    tap 1110 $y; settle 5; echo "tap middle: $(kbd_state)" >> "$OUT/real.txt"
    up || { tap $x $y; settle 5; }
    note_kbd row041_${n}_side_words
    if up; then adb shell input text ZZ; settle 4; note_kbd row041_${n}_side_typed; close_kbd; see row041_${n}_side_after; fi
done
finish_script
