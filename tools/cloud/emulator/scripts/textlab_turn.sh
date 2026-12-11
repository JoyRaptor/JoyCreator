# TAB-d: TextLab turns sideways and back in the middle of an edit and keeps everything: the words typed, a slider moved,
# the slider tab that is open, the look's name, Undo, and the room itself (the same activity, not recreated: the
# manifest lists orientation in configChanges, so a turn rearranges the room in place). Sideways shot: picture and its
# rows on the left, sliders on the right. Prints CHECK lines and "TEXTLAB_TURN: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
CHECKS=0; FAILS=0
check() { CHECKS=$((CHECKS+1)); if [ "$2" = 1 ]; then echo "CHECK $1: PASS ${3:-}"; else FAILS=$((FAILS+1)); echo "CHECK $1: FAIL ${3:-}"; fi; }
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rot() {
    adb shell wm user-rotation free >/dev/null 2>&1
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rot EXIT
turn() {
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "$1"
    adb shell wm user-rotation lock "$1" >/dev/null 2>&1
    settle 6
}
# The tablet AVD is landscape by nature (2560x1800), so rotation 1 turns it upright: pick by the physical shape (run 48724736460)
PHYS=$(adb shell wm size | tr -d '\r' | grep -m1 'Physical' | grep -oE '[0-9]+x[0-9]+')
if [ "${PHYS%x*}" -gt "${PHYS#*x}" ]; then UP=1; SIDE=0; else UP=0; SIDE=1; fi
echo "physical $PHYS: upright = rotation $UP, sideways = rotation $SIDE"
record() { adb shell dumpsys activity activities | tr -d '\r' | grep -m1 -oE 'ActivityRecord\{[0-9a-f]+ u0 [^ ]*TextLabActivity'; }

# fdump <label>: a fresh dump (uiautomator fails now and then while the keyboard is up or the stage moves, and the old
# /sdcard/ui.xml stayed behind, so a whole run read stale screens: run 48722287969)
fdump() {
    for i in 1 2 3 4 5 6; do
        adb shell rm -f /sdcard/ui.xml
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q '<hierarchy' /tmp/ui.xml && { cp /tmp/ui.xml "$OUT/ui_$1.xml"; return 0; }
        settle 2
    done
    echo "no fresh dump for $1"; : > /tmp/ui.xml
}
# tapdesc <prefix>: tap the first node whose content-desc starts with prefix
tapdesc() {
    fdump tap >/dev/null
    local xy; xy=$(python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if (n.get("content-desc") or "").startswith(sys.argv[2]):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
)
    [ -n "$xy" ] && tap $xy
}
# state <label>: the room as text (words, look name, Undo enabled, the slider labels shown, Thickness's value if shown)
state() {
    fdump "$1" >/dev/null
    python3 - /tmp/ui.xml <<'PY'
import sys, xml.etree.ElementTree as ET
nodes = list(ET.parse(sys.argv[1]).getroot().iter("node"))
words = next((n.get("text") for n in nodes if n.get("class", "").endswith("EditText")), "")
undo = next((n.get("content-desc") for n in nodes if n.get("text") == "undo"), "?")   # "Undo: Thickness" / "Nothing to undo"
thick = next((nodes[i + 1].get("text") for i, n in enumerate(nodes[:-1]) if n.get("text") == "Thickness"), "")
labels = [n.get("content-desc") for n in nodes if n.get("class", "").endswith("SeekBar") and n.get("content-desc")]
print("WORDS=" + words)
print("UNDO=" + str(undo))
print("THICK=" + thick)
print("LABELS=" + "|".join(labels[:4]))   # the first four sliders: enough to name the open tab, all on screen either way
PY
}
val() { grep "^$1=" "$2" | head -1 | cut -d= -f2-; }

turn $UP
adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 14
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
state start > /tmp/s0.txt; cat /tmp/s0.txt
T0=$(val THICK /tmp/s0.txt)

# 1. type words
fdump start2 >/dev/null
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "TITAN")
[ -z "$xy" ] && xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Your words")
tap $xy; settle 3
for i in $(seq 1 12); do adb shell input keyevent KEYCODE_DEL; done
adb shell input keyevent KEYCODE_MOVE_END
for i in $(seq 1 12); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text ZORB; settle 4
key 4; settle 2   # the keyboard down (Back hides it; the room stays)
# 2. move Thickness: tap at 85% of its slider, aimed from the freshest dump that has it (start's dump holds the same
# layout), and again until the value really changes (an empty dump left the slider untouched: phone run 48729185079)
for i in 1 2 3 4; do
    fdump move >/dev/null
    xy=""
    for f in /tmp/ui.xml "$OUT/ui_start2.xml" "$OUT/ui_start.xml"; do
        [ -s "$f" ] || continue
        xy=$(python3 - "$f" <<'PY' 2>/dev/null
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("class", "").endswith("SeekBar") and n.get("content-desc") == "Thickness":
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print(x0 + (x1 - x0) * 85 // 100, (y0 + y1) // 2); break
PY
)
        [ -n "$xy" ] && break
    done
    echo "Thickness slider tap at $xy"
    [ -n "$xy" ] && tap $xy; settle 3
    state edited > /tmp/s1.txt; cat /tmp/s1.txt
    T1=$(val THICK /tmp/s1.txt)
    [ -n "$T1" ] && [ "$T1" != "$T0" ] && break
done
T1=$(val THICK /tmp/s1.txt)
check "the words took" "$([ "$(val WORDS /tmp/s1.txt)" = ZORB ] && echo 1 || echo 0)" "($(val WORDS /tmp/s1.txt))"
check "the slider moved" "$([ -n "$T1" ] && [ "$T1" != "$T0" ] && echo 1 || echo 0)" "($T0 -> $T1)"
# 3. open another slider tab
tapdesc "The Depth sliders"; settle 3
state depth > /tmp/s2.txt
L2=$(val LABELS /tmp/s2.txt); echo "Depth tab: $L2"
R0=$(record); P0=$(adb shell pidof "$PKG" | tr -d '\r')
shot textlab_up_mid_edit

# 4. turn sideways mid-edit
turn $SIDE
shot textlab_side
adb exec-out screencap -p > "$OUT/textlab_side.png"
state side > /tmp/s3.txt; cat /tmp/s3.txt
R1=$(record); P1=$(adb shell pidof "$PKG" | tr -d '\r')
echo "activity before: $R0 ($P0); after: $R1 ($P1)"
check "the room is not recreated by the turn (same activity, same process)" "$([ -n "$R0" ] && [ "$R0" = "$R1" ] && [ "$P0" = "$P1" ] && echo 1 || echo 0)"
check "sideways: the words are kept" "$([ "$(val WORDS /tmp/s3.txt)" = ZORB ] && echo 1 || echo 0)" "($(val WORDS /tmp/s3.txt))"
check "sideways: the open slider tab is kept" "$([ -n "$L2" ] && [ "$(val LABELS /tmp/s3.txt)" = "$L2" ] && echo 1 || echo 0)"
check "sideways: Undo still offers the slider move" "$([ "$(val UNDO /tmp/s3.txt)" = "$(val UNDO /tmp/s2.txt)" ] && [ "$(val UNDO /tmp/s3.txt)" = "Undo: Thickness" ] && echo 1 || echo 0)" "($(val UNDO /tmp/s3.txt))"
# picture left, sliders right: the first slider's left edge is past the middle of the screen
fdump sidecheck >/dev/null
python3 - /tmp/ui.xml <<'PY' | tee /tmp/side.txt
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
w = max(int(re.findall(r"\d+", n.get("bounds"))[2]) for n in root.iter("node") if n.get("bounds"))
bars = [list(map(int, re.findall(r"\d+", n.get("bounds")))) for n in root.iter("node")
        if n.get("class", "").endswith("SeekBar") and n.get("content-desc")]
print("screen width %d; sliders' left edges %s" % (w, [b[0] for b in bars[1:4]]))
print("RIGHT=%d" % (1 if len(bars) > 1 and all(b[0] > w // 2 for b in bars[1:]) else 0))
PY
check "sideways: sliders on the right half" "$(grep -o 'RIGHT=[01]' /tmp/side.txt | cut -d= -f2)"
# 5. the moved slider's value, then Undo puts it back
# open Shape until Thickness shows (a tap aimed from a failed dump went nowhere: phone run 48726792142)
for i in 1 2 3 4; do
    tapdesc "The Shape sliders"; settle 3
    state side_shape > /tmp/s4.txt
    [ -n "$(val THICK /tmp/s4.txt)" ] && break
done
check "sideways: the moved slider keeps its value" "$([ "$(val THICK /tmp/s4.txt)" = "$T1" ] && echo 1 || echo 0)" "($(val THICK /tmp/s4.txt) vs $T1)"
tapdesc "Undo"; settle 3
state undone > /tmp/s5.txt
check "sideways: one Undo puts the slider back" "$([ "$(val THICK /tmp/s5.txt)" = "$T0" ] && [ "$(val UNDO /tmp/s5.txt)" != "Undo: Thickness" ] && echo 1 || echo 0)" "($(val THICK /tmp/s5.txt) vs $T0, $(val UNDO /tmp/s5.txt))"
# 6. turn back upright
turn $UP
shot textlab_up_again
state up_again > /tmp/s6.txt; cat /tmp/s6.txt
check "upright again: the words are kept" "$([ "$(val WORDS /tmp/s6.txt)" = ZORB ] && echo 1 || echo 0)"
check "upright again: the same room" "$([ "$(record)" = "$R0" ] && echo 1 || echo 0)"
# 7. a fresh start while the device is already sideways lays the room out sideways too
adb shell am force-stop "$PKG"; settle 2
turn $SIDE
adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 14
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot textlab_side_fresh
fdump side_fresh >/dev/null
python3 - /tmp/ui.xml <<'PY' | tee /tmp/fresh.txt
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
b = [list(map(int, re.findall(r"\d+", n.get("bounds")))) for n in root.iter("node") if n.get("bounds")]
w = max(x[2] for x in b); h = max(x[3] for x in b)
bars = [list(map(int, re.findall(r"\d+", n.get("bounds")))) for n in root.iter("node")
        if n.get("class", "").endswith("SeekBar") and n.get("content-desc")]
print("fresh sideways window %dx%d; sliders' left edges %s" % (w, h, [x[0] for x in bars[:3]]))
print("FRESH=%d" % (1 if w > h and bars and all(x[0] > w // 2 for x in bars) else 0))
PY
check "a fresh start sideways: wide window, sliders on the right" "$(grep -o 'FRESH=[01]' /tmp/fresh.txt | cut -d= -f2)"
turn $UP
crash=$(adb logcat -d -b crash | grep -c "com.fadcam")
check "no crash" "$([ "$crash" -eq 0 ] && echo 1 || echo 0)"
adb shell am force-stop "$PKG"
echo "TEXTLAB_TURN: $((CHECKS-FAILS)) passed, $FAILS failed"
echo "script done"
