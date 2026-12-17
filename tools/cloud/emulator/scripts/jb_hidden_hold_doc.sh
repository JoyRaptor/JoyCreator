# DOC-1i (last two): (1) a play-while-held Animation board: the board menu's "Play only while held (UI hidden)" is ticked, the UI
# is hidden with four fingers, a finger held on the board plays it and lifting stops it, and a quick tap no longer toggles play;
# (2) a Document board (a long .md in the Joy folder) locked, the UI hidden, one finger drags up on it: the page scrolls.
# The app's own log (tag JoyBrushHiddenTap) says what happened: the emulator draws paint blank, so pictures cannot.
# Before a pen is seen a finger draws (G1), so the pen-seen flag is set in the app's preferences first, as a pen would.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
result() { echo "$1" | tee -a "$OUT/result.txt"; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
# A page far taller than a 400x500 board shows: 120 short lines.
python3 - > /tmp/scrolltest.md <<'PY'
print("# Scroll test\n")
for i in range(1, 121): print("Line %d of the scroll test page, long enough to be read.\n" % i)
PY
adb push /tmp/scrolltest.md "$F/scrolltest.md" >/dev/null
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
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

AX=730; AY=700
make_board "Animation board" anim 560 500 900 900
# ---- 1. Document board: Tools > Document board, drag where it goes, pick the long document from the Joy folder's list
tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
tap_text "=Document board" >/dev/null 2>&1 || tap_text "Document board" >/dev/null 2>&1 || { result "FAIL no Document board row in Tools"; list tools_doc 40; }
settle 3
swipe 120 1000 520 1500 600; settle 4; shot 20_doc_dragged; list 20_doc_dragged 40
if tap_text "scrolltest" >/dev/null 2>&1; then settle 5; result "PASS picked scrolltest.md from the Joy folder's list"; else result "FAIL scrolltest.md was not in the document list (20_doc_dragged)"; fi
shot 21_doc_picked; list 21_doc_picked 40
tap_text "=Apply" >/dev/null 2>&1 && settle 4
tap_text "Unlocked:" >/dev/null 2>&1 && echo "locked doc" || echo "no lock button for the document board"
settle 2; shot 22_doc_locked

# ---- 2. Animation board menu: Play only while held
dump menu0
python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "animation board" | head -3 > "$OUT/anim_icons.txt"
IC=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "animation board" 0)
if [ -n "$IC" ]; then
    set -- $IC; hold "$1" "$2" 1500; settle 3; shot 30_board_menu; list 30_board_menu 30
    tap_text "Play only while held" >/dev/null 2>&1 && result "PASS board menu has Play only while held" || result "FAIL the board menu has no Play only while held row (30_board_menu)"
    settle 2
else result "FAIL no Animation board icon to hold for its menu (anim_icons.txt)"; fi

# ---- 3. Hide the UI, hold a finger on the animation board
four_finger_tap; settle 3
expect "UI hidden" "four-finger tap hides the UI"
hold "$AX" "$AY" 2500 & HP=$!
settle 1; shot 31_anim_held_playing
wait $HP; settle 1
hidden_log | grep -q "hidden hold: playing" && result "PASS a finger held on the board plays it" || result "FAIL holding the board did not play it (hidden_log.txt)"
hidden_log | grep -q "hidden hold: lifted, stopped" && result "PASS lifting the finger stops it" || result "FAIL lifting the finger did not stop it"
shot 32_anim_lifted
n=$(hidden_log | grep -c "hidden tap: \(playing\|stopped\)")
tap "$AX" "$AY"; settle 2
m=$(hidden_log | grep -c "hidden tap: \(playing\|stopped\)")
[ "$n" = "$m" ] && result "PASS a quick tap on a play-while-held board does not toggle play" || result "FAIL a quick tap toggled a play-while-held board"

# ---- 4. Hidden UI, one finger scrolls the document board
swipe 320 1400 320 1100 500; settle 2; shot 40_doc_scrolled
hidden_log | grep -q "document scrolled" && result "PASS a finger scrolled the document board while the UI was hidden ($(hidden_log | grep 'document scrolled' | tail -1 | sed 's/.*JoyBrushHiddenTap[^:]*: //'))" || result "FAIL no document scroll was logged (hidden_log.txt, 40_doc_scrolled)"

four_finger_tap; settle 3
hidden_log > "$OUT/hidden_log.txt"
adb logcat -d | grep -A8 "FATAL EXCEPTION" | head -20 > "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "FAIL the app crashed (crash.txt)" || result "PASS no crash"
cat "$OUT/result.txt"
