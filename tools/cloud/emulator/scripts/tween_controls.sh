# TWEEN-LIVE controls on the emulator: a new animation board, the frame menu's "Tween to next frame", the strip cell
# saying it tweens (and its hold count), the tick box ticked, one Undo taking it away.
# The emulator draws live paint blank (software GPU): judge the chrome and the strip, not strokes.
cells() {   # every strip cell's full spoken label (the hover label says hold and tween)
    dump "$1"
    grep -o 'content-desc="Frame [^"]*"' /tmp/ui.xml | sed 's/content-desc=//' | tee -a "$OUT/cells.txt"
}
frame_menu() { hold_text "Add a frame" 1300; settle 3; }

adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind animation --es jb_ratio 4:3 >/dev/null
settle 12
shot 01_animation_board
echo "=== one frame"; cells 01_animation_board

# A second frame (a copy), then back to frame 1: the tween slides frame 1 into frame 2.
tap_text "Add a frame" >/dev/null; settle 3
tap_text "Frame 1." >/dev/null; settle 2
shot 02_two_frames
echo "=== two frames"; cells 02_two_frames

frame_menu
shot 03_frame_menu
dump 03_frame_menu; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "tween|hold|duplicate|link|blank|delete" | head
if tap_text "Tween to next frame" >/dev/null 2>&1; then
    echo "RESULT menu: Tween to next frame tapped"
else
    echo "RESULT menu: Tween to next frame NOT found"
fi
settle 2
shot 03b_tick_box_ticked
key 4; settle 2   # the tick box leaves the menu open; Back closes it
shot 04_tween_on
echo "=== tween on"; cells 04_tween_on
dump 04_tween_on; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "held|tick|slide|tween" | head

frame_menu
shot 05_menu_again
dump 05_menu_again
# The setting is a tick box (TWN-b): ticked now, its hover label still starts "Tween to next frame".
if grep -o '<node[^>]*content-desc="Tween to next frame[^"]*"[^>]*>' /tmp/ui.xml | grep -q 'checked="true"'; then
    echo "RESULT menu: tween tick box is ticked"
else
    echo "RESULT menu: tween tick box NOT ticked"
fi
key 4; settle 2
# Frame 2 current: frame 1 is no longer pink (current), so its cell shows the tween colour (cyan) and a cyan x2.
tap_text "Frame 2." >/dev/null; settle 2
shot 05b_tweening_cell_not_current
tap_text "Frame 1." >/dev/null; settle 2

tap_text "Undo (or tap" >/dev/null; settle 3
shot 06_after_undo
echo "=== after one undo"; cells 06_after_undo
