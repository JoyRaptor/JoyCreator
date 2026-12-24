# UI-JBRAND (JoyBrush on brand): a shot of each rebuilt surface, upright and sideways. Starts JoyBrush directly.
# Joybot's panel (tiles + each group's rows + ask box), the Look sheet and the strip backings, the brush editor's
# top bar (check, not x), the tilt pad in Phone and Manual with the water gauge (watercolour in hand).
# The emulator draws live paint blank (software GPU): judge the chrome, not the strokes.
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 5; }
rotation_note() { echo "$1: $(adb shell dumpsys window displays 2>/dev/null | grep -m1 -o 'cur=[0-9]*x[0-9]*')" >> "$OUT/rotation.txt"; }

joybot() { tap_text "Joybot" >/dev/null 2>&1; settle 2; }
away() { key 4; settle 1; }

panels() {   # $1 = up | side
    local s="$1"
    shot "canvas_$s"; rotation_note "canvas_$s"
    joybot
    shot "joybot_panel_$s"; dump "joybot_panel_$s"
    for g in "Fingers and pen:" "Tilt:" "Paint physics:" "Files:" "Layers:" "Screen:" "Look:"; do
        tap_text "$g" >/dev/null 2>&1; settle 2
        name=$(echo "$g" | tr -d ': ' | tr 'A-Z' 'a-z')
        shot "group_${name}_$s"
    done
    tap_text "Look…" >/dev/null 2>&1; settle 2
    shot "look_sheet_$s"; dump "look_sheet_$s"
    away
}

adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
rot 0
panels up

# The strip's four backings (Look: Strip + layers backing), upright.
joybot; tap_text "Look:" >/dev/null 2>&1; settle 2; tap_text "Look…" >/dev/null 2>&1; settle 2
for b in glass invisible black dark; do
    tap_text "Strip + layers backing" >/dev/null 2>&1; settle 2
    away; shot "strip_$b"; joybot; tap_text "Look…" >/dev/null 2>&1; settle 2
done
# ART-1 round 3: the upright size wedge beside its number, and headings on the gradient underline (both Look settings).
tap_text "Size button" >/dev/null 2>&1; settle 2
tap_text "Headings" >/dev/null 2>&1; settle 2
shot "look_sheet_underline"
away; shot "strip_wedge"
# The rest of the run keeps the wedge and the underline, so the editor and tilt pad shots show them too.

# The brush editor's top bar: a check, never an x.
tap_text "tap again for the brushes" >/dev/null 2>&1; settle 2
tap_text "=Watercolour" >/dev/null 2>&1; settle 2
shot "shelf_watercolour"
hold_text "=Round" 1100 >/dev/null 2>&1; settle 3
shot "editor_watercolour"; dump "editor_watercolour"
tap_text "Done. Your changes" >/dev/null 2>&1 || away; settle 2

# Tilt pad: switch it on (Tilt group), Phone mode first, then Manual. Watercolour is in hand: the gauge shows.
joybot; tap_text "Tilt:" >/dev/null 2>&1; settle 2
tap_text "=Tilt pad" >/dev/null 2>&1
# The system bars come back for a moment after the Back key and cover the pad's toggle: let them fade first.
settle 6
shot "tilt_pad_phone"; dump "tilt_pad_phone"
tap_text "Tilt pad follows the phone" >/dev/null 2>&1; settle 2
shot "tilt_pad_manual"; dump "tilt_pad_manual"
# Scrub the water gauge down two steps (hold and drag): its step name shows while dragging.
python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Water:" 0 | while read -r x y; do
    adb shell input swipe "$x" "$y" "$x" "$((y + 90))" 1200
done
settle 1
shot "gauge_after_scrub"; dump "gauge_after_scrub"

# Sideways (Manual mode lets the screen turn).
rot 1
panels side
shot "tilt_pad_side"
rot 0
