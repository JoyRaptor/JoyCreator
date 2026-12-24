# DOC-1i (12-16): taps while the UI is hidden. A real four-finger tap (four slots through the emulator's touch screen,
# sendevent) hides the UI; then a one-finger tap on an Animation board plays it and a second stops it, a tap on a Tile
# board turns its tile on and off, a tap off any board does nothing; four fingers again bring the UI back. The app's
# own log (tag JoyBrushHiddenTap) says what each tap did: the emulator draws paint blank, so pictures cannot.
# Before a pen is seen a finger draws (G1), so the pen-seen flag is set in the app's preferences first, as a pen would.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
result() { echo "$1" | tee -a "$OUT/result.txt"; }
adb shell am force-stop "$PKG"
cat > "$OUT/joybrush.canvas.xml" <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="penSeen" value="true" />
</map>
XML
adb push "$OUT/joybrush.canvas.xml" /data/local/tmp/joybrush.canvas.xml >/dev/null
adb shell chmod 644 /data/local/tmp/joybrush.canvas.xml
adb shell "run-as $PKG mkdir -p shared_prefs"
adb shell "run-as $PKG cp /data/local/tmp/joybrush.canvas.xml shared_prefs/joybrush.canvas.xml"
adb shell "run-as $PKG cat shared_prefs/joybrush.canvas.xml" | tee "$OUT/pen_seen_prefs.txt"
grep -q penSeen "$OUT/pen_seen_prefs.txt" || result "FAIL setup: the pen-seen flag could not be set (finger taps would draw, G1)"
adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas; list 00_canvas 40

# Every multi-touch device and its axes, for the record (the emulator has one per possible display).
adb shell getevent -pl 2>/dev/null | tr -d '\r' > "$OUT/getevent_devices.txt"
CANDS=$(awk '/^add device/ {d=$4} /ABS_MT_POSITION_X/ {print d}' "$OUT/getevent_devices.txt" | sort -u -V)
SW=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: \([0-9]*\)x.*/\1/')
SH=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*x\([0-9]*\)$/\1/')
axis_max() { adb shell getevent -pl "$1" | tr -d '\r' | grep " $2 " | sed 's/.*max \([0-9]*\).*/\1/' | head -1; }

# Four fingers down together and up together as ONE write each: a sendevent per value is a process each, and the ten it
# took to lift four fingers made the first run's "tap" too slow to be a tap. input_event on this 64-bit emulator is
# 24 bytes: a zero timeval (the kernel stamps it), type, code, value. Run 3 (49966549747): the kernel took the fingers but
# the app saw no tap; the down carried no pressure, which a device with a pressure axis reads as no touch. Now pressure
# and width are given when the device has them.
make_bins() {   # $1 = device
    local mx my mp mw
    mx=$(axis_max "$1" ABS_MT_POSITION_X); my=$(axis_max "$1" ABS_MT_POSITION_Y)
    mp=$(axis_max "$1" ABS_MT_PRESSURE); mw=$(axis_max "$1" ABS_MT_TOUCH_MAJOR)
    echo "device $1: x 0..$mx y 0..$my pressure ${mp:-none} major ${mw:-none} for ${SW}x${SH}"
    python3 - "$OUT" "$SW" "$SH" "$mx" "$my" "${mp:-0}" "${mw:-0}" <<'PY'
import struct, sys
out, sw, sh, mx, my, mp, mw = sys.argv[1], *map(int, sys.argv[2:])
ev = lambda t, c, v: struct.pack("<qqHHi", 0, 0, t, c, v)
down, up = b"", b""
for s in range(4):
    x = (sw // 2 - 240 + s * 160) * mx // sw
    y = (sh // 2 + 500) * my // sh
    down += ev(3, 47, s) + ev(3, 57, 200 + s) + ev(3, 53, x) + ev(3, 54, y)
    if mw: down += ev(3, 48, max(1, mw // 8))
    if mp: down += ev(3, 58, max(1, mp // 2))
    up += ev(3, 47, s) + ev(3, 57, -1)
down += ev(1, 330, 1) + ev(0, 0, 0)
up += ev(1, 330, 0) + ev(0, 0, 0)
open(out + "/four_down.bin", "wb").write(down)
open(out + "/four_up.bin", "wb").write(up)
PY
    adb push "$OUT/four_down.bin" /data/local/tmp/four_down.bin >/dev/null
    adb push "$OUT/four_up.bin" /data/local/tmp/four_up.bin >/dev/null
}
four_finger_tap() { adb shell "cat /data/local/tmp/four_down.bin > $DEV; sleep 0.08; cat /data/local/tmp/four_up.bin > $DEV"; }
hidden_log() { adb logcat -d -s JoyBrushHiddenTap:I | grep -v "^-----" ; }
expect() {   # $1 = what the log must now say last, $2 = check name
    settle 2
    local last; last=$(hidden_log | tail -1)
    echo "$last" >> "$OUT/hidden_log_steps.txt"
    if echo "$last" | grep -q "$1"; then result "PASS $2 ($(echo "$last" | sed 's/.*JoyBrushHiddenTap[^:]*: //'))"
    else result "FAIL $2: wanted '$1', the log's last line: ${last:-none}"; fi
}

make_board() {   # $1 = row in Tools, $2 = tag, drag x0 y0 x1 y1
    tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
    tap_text "=$1" >/dev/null 2>&1 || tap_text "$1" >/dev/null 2>&1 || { result "FAIL setup: no row $1 in Tools"; list "tools_$2" 40; }
    settle 3
    swipe "$3" "$4" "$5" "$6" 600; settle 3
    tap_text "=Apply" >/dev/null 2>&1 || echo "no Apply button for $1"
    settle 5; shot "${2}_made"; list "${2}_made" 40
    # A new board starts unlocked (edges and handles take the touch): lock it, as a person would before drawing.
    tap_text "Unlocked:" >/dev/null 2>&1 && echo "locked $1" || echo "no lock button for $1"
    settle 2; shot "${2}_locked"
}
# ---- 0. On the empty canvas: find the device whose four fingers the app takes (each candidate in turn), then
# four fingers hide the UI and four again bring it back.
DEV=""
for d in $CANDS; do
    DEV=$d; make_bins "$d"
    adb shell "timeout 3 getevent -lt $d" > "$OUT/getevent_four_$(basename $d).txt" 2>&1 &
    settle 1; four_finger_tap; settle 3; wait
    if hidden_log | grep -q "UI hidden"; then echo "the app took four fingers from $d"; break; fi
    DEV=""
done
if [ -z "$DEV" ]; then
    shot 05a_no_device
    result "FAIL setup: no touch device's four fingers reached the app (getevent_devices.txt, getevent_four_*.txt)"
    DEV=$(echo "$CANDS" | head -1); make_bins "$DEV"
else
    shot 05a_clean_hidden
    expect "UI hidden" "four fingers on the empty canvas hide the UI"
    four_finger_tap; settle 3
    shot 05b_clean_shown
fi

make_board "Animation board" anim 560 500 900 900
make_board "Tile board" tile 150 1350 500 1700
AX=730; AY=700; TX=325; TY=1525

# ---- 1. A tap before hiding does not reach the boards (the UI is up)
tap "$AX" "$AY"; settle 2
if hidden_log | grep -q "hidden tap"; then result "FAIL a tap with the UI showing reached a board"; else result "PASS a tap with the UI showing reaches no board"; fi

# ---- 2. Four fingers hide the UI
four_finger_tap; settle 3
shot 10_hidden; list 10_hidden 20
expect "UI hidden" "four-finger tap hides the UI"

# ---- 3. Animation board: tap plays, tap stops
tap "$AX" "$AY"; settle 1; shot 11_anim_playing
expect "playing" "tap on the Animation board plays it"
tap "$AX" "$AY"; settle 1; shot 12_anim_stopped
expect "stopped" "second tap on the Animation board stops it"

# ---- 4. Tile board: tap turns the tile on, tap turns it off
tap "$TX" "$TY"; settle 2; shot 13_tile_on
expect "tile on" "tap on the Tile board turns its tile on"
tap "$TX" "$TY"; settle 2; shot 14_tile_off
expect "tile off" "second tap on the Tile board turns it off"

# ---- 5. Off any board: nothing
tap 150 300; settle 1
# Off the drawn boards the finger is on the page's own board (Board 1), which takes no tap: nothing happens either way.
expect "no board\|takes no tap" "a tap off the drawn boards does nothing"

# ---- 6. Four fingers bring the UI back; taps stop reaching boards
four_finger_tap; settle 3
shot 15_shown_again; list 15_shown_again 30
n_before=$(hidden_log | wc -l)
tap "$AX" "$AY"; settle 2
n_after=$(hidden_log | wc -l)
if [ "$n_after" -eq "$n_before" ]; then result "PASS after four fingers again, taps reach no board (UI back)"; else result "FAIL after four fingers again a tap still reached a board"; fi

hidden_log > "$OUT/hidden_log.txt"
adb logcat -d | grep -A8 "FATAL EXCEPTION" | head -20 > "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "FAIL the app crashed (crash.txt)" || result "PASS no crash"
cat "$OUT/result.txt"
