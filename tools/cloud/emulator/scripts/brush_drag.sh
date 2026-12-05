# The current-brush button's drag (owner 12-04, job BRUSH-DRAG): press the brush button, drag up (size HUD, live),
# go sideways onto the drawing (size snaps back, eyedropper ring + hint), come back (size scrubber again), lift.
# Then a plain drag up and lift (size kept), a tap (brushes open) and a hold (its settings open).
# The finger is held down between shots through the emulator's touch screen (sendevent), so each stage is seen mid-drag.
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
shot canvas
dump canvas
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "drag up or down for its size")
[ -n "$xy" ] || { echo "RESULT no brush button with the drag label"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; exit 1; }
set -- $xy; BX=$1; BY=$2
echo "brush button at $BX,$BY"
SW=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: \([0-9]*\)x.*/\1/')
# The drawing lies away from the strip's edge.
if [ "$BX" -lt $((SW / 2)) ]; then SIDE=1; else SIDE=-1; fi

list=$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ {d=$4} /^ *name:/ {n=$2} /ABS_MT_POSITION_X/ {print d, n}')
DEV=$(echo "$list" | awk '$2 ~ /multi_touch_1"$/ {print $1; exit}')
[ -n "$DEV" ] || DEV=$(echo "$list" | awk '{s=$1; sub(/.*event/, "", s); print s, $1}' | sort -n | head -1 | awk '{print $2}')
MX=$(adb shell getevent -pl "$DEV" | tr -d '\r' | grep ABS_MT_POSITION_X | sed 's/.*max \([0-9]*\).*/\1/')
MY=$(adb shell getevent -pl "$DEV" | tr -d '\r' | grep ABS_MT_POSITION_Y | sed 's/.*max \([0-9]*\).*/\1/')
MP=$(adb shell getevent -pl "$DEV" | tr -d '\r' | grep ABS_MT_PRESSURE | sed 's/.*max \([0-9]*\).*/\1/')
SH=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*x\([0-9]*\)$/\1/')
echo "touch screen $DEV (0..$MX x 0..$MY) for ${SW}x${SH}"

# Down and the first moves go in ONE adb call: a separate call took longer than the long-press timeout on the emulator,
# so the press read as a hold and opened the brush's settings (run 47492243305).
finger_down_to() {  # x0 y0 x1 y1: press at the first point and drag to the second
    local c="d=$DEV; sendevent \$d 3 47 0; sendevent \$d 3 57 88" i
    [ -n "$MP" ] && c="$c; sendevent \$d 3 58 $(( MP / 2 + 1 ))"
    c="$c; sendevent \$d 3 53 $(( $1 * MX / SW )); sendevent \$d 3 54 $(( $2 * MY / SH )); sendevent \$d 1 330 1; sendevent \$d 0 0 0"
    adb shell "$c$(steps "$@")"
}
steps() {   # x0 y0 x1 y1: ten moves as sendevent commands
    local c="" i
    for i in 1 2 3 4 5 6 7 8 9 10; do
        c="$c; sendevent \$d 3 53 $(( ($1 + ($3 - $1) * i / 10) * MX / SW )); sendevent \$d 3 54 $(( ($2 + ($4 - $2) * i / 10) * MY / SH )); sendevent \$d 0 0 0"
    done
    echo "$c"
}
finger_to() {   # x0 y0 x1 y1, in 10 steps
    local c="d=$DEV" i
    for i in 1 2 3 4 5 6 7 8 9 10; do
        c="$c; sendevent \$d 3 53 $(( ($1 + ($3 - $1) * i / 10) * MX / SW )); sendevent \$d 3 54 $(( ($2 + ($4 - $2) * i / 10) * MY / SH )); sendevent \$d 0 0 0"
    done
    adb shell "$c"
}
finger_up() { adb shell "d=$DEV; sendevent \$d 3 57 -1; sendevent \$d 1 330 0; sendevent \$d 0 0 0"; }

UPY=$((BY - 260))
FARX=$((BX + SIDE * 420))
BACKX=$((BX + SIDE * 20))

# 1. The full round trip.
finger_down_to "$BX" "$BY" "$BX" "$UPY"; settle 2; shot drag_1_size_up
finger_to "$BX" "$UPY" "$FARX" "$UPY"; settle 3; shot drag_2_sideways_colour
finger_to "$FARX" "$UPY" "$BACKX" "$UPY"; settle 2; shot drag_3_back_to_size
finger_to "$BACKX" "$UPY" "$BACKX" $((UPY - 120)); settle 2; shot drag_4_size_again
finger_up; settle 2; shot drag_5_lifted

# 2. A sideways pick lifted on the drawing (takes the colour there).
finger_down_to "$BX" "$BY" "$FARX" "$BY"; settle 3; shot pick_1_over_drawing
finger_up; settle 2; shot pick_2_lifted

# 3. Tap = the brushes; 4. hold = this brush's settings.
tap "$BX" "$BY"; settle 2; shot tap_brushes; dump tap_brushes
key 4; settle 2
hold "$BX" "$BY" 1100; settle 3; shot hold_settings; dump hold_settings
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
key 4; settle 1
echo "RESULT done"
