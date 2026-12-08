# TWEEN-LIVE controls on the emulator: a new animation board, the frame menu's "Tween to next frame", the strip cell
# turning cyan with its hold count, the sentence for a one-tick frame, undo. The emulator draws live paint blank
# (software GPU): judge the chrome and the strip, not strokes. Exploratory: each step prints the screen's labels.
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-60}; }

adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind animation --es jb_ratio 4:3 >/dev/null
settle 12
shot 01_animation_board
echo "=== board labels"; list 01_animation_board 80

# The strip's add-frame button: a tap duplicates, a hold opens the Frame menu.
opened=0
for label in "Add frame" "Duplicate frame" "New frame" "add frame" "+"; do
    if hold_text "$label" 1200 >/dev/null 2>&1; then echo "held: $label"; opened=1; break; fi
done
settle 3
shot 02_after_hold
echo "=== after hold"; list 02_after_hold 60

if tap_text "Tween to next frame" >/dev/null 2>&1; then
    echo "RESULT menu: Tween to next frame found and tapped"
    settle 3
    shot 03_tween_on
    echo "=== after tween on"; list 03_tween_on 60
    # The menu again: the row now says "Stop the tween".
    for label in "Add frame" "Duplicate frame" "New frame" "add frame" "+"; do hold_text "$label" 1200 >/dev/null 2>&1 && break; done
    settle 3
    shot 04_menu_again
    if find_ui "Stop the tween" >/dev/null 2>&1; then echo "RESULT menu: row reads Stop the tween"; else echo "RESULT menu: Stop the tween missing"; fi
    key 4; settle 2
    # Undo: one step takes the tween (and the hold of 2) away.
    tap_text "Undo" >/dev/null 2>&1 || echo "no Undo label"
    settle 3
    shot 05_after_undo
    echo "=== after undo"; list 05_after_undo 40
else
    echo "RESULT menu: Tween to next frame NOT found (opened=$opened)"
fi
