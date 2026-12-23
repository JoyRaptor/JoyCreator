# Which line leaves a cel with "lines but no saved look" on an animation board? One line at a time: inside the board,
# across its edge, outside it; then a second layer and a second frame. The folder copy of the drawing is kept after each.
. "$HERE_LIB/lib_owed.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
W=$(adb shell wm size | tail -1 | grep -o '[0-9]*x' | tr -d x); H=$(adb shell wm size | tail -1 | grep -o 'x[0-9]*' | tr -d x)
px() { echo $((W * $1 / 100)); }; py() { echo $((H * $1 / 100)); }
pen() { adb shell input stylus swipe "$(px $1)" "$(py $2)" "$(px $3)" "$(py $4)" 350; settle 3; }
step() {   # <name>: save by going home, keep the folder's copy, count the refusals
    adb shell input keyevent 3; settle 10
    adb pull "/sdcard/Documents/JoyCreatorTest/My drawing.joybrush" "$OUT/drawing_$1.joybrush" >/dev/null 2>&1
    say "STEP $1: $(adb logcat -d | grep -c 'no saved look') refusals so far, $(stat -c %s "$OUT/drawing_$1.joybrush" 2>/dev/null || echo no) bytes"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 10; shot "$1"
}
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || say "STEP choose_folder stopped early"
settle 3
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind animation --es jb_ratio 4:3 >/dev/null
settle 20; shot board
pen 30 45 60 48; step 1_inside
pen 30 30 40 52; step 2_across
pen 30 28 70 30; step 3_outside
has "Add a layer above" || { tap_text "=Layers" >/dev/null; settle 3; }
tap_text "Add a layer above" >/dev/null; settle 3; step 4_newlayer
pen 30 55 60 58; step 5_second_layer_inside
tap_text "=Layers" >/dev/null; settle 3
tap_text "Add a frame" >/dev/null; settle 4; step 6_second_frame
adb logcat -d | grep -m1 -B2 -A3 "no saved look" > "$OUT/refusal.txt"
say "DONE lines"
