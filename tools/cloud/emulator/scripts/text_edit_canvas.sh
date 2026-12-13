# Studio on-picture text: can a person get a caret and the keyboard in a title box? (owner report 12-13: "I cannot
# find out how to edit a text box ... no blinking cursor with a long hold, a double tap, or anything").
# Each way in from a fresh copy of the keyboard-check project: double tap the words, hold the words, double tap the
# title's bar on the timeline, then tap the words. real.txt says, for each, whether an editor was on the box, whether it
# had focus, and whether the keyboard came; the pictures show where the drawer sits against the box.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
seed

# hello_xy: the centre of the title "HELLO" in the picture (centre 0.5, 0.35 of a 720x1280 clip fitted in the preview)
hello_xy() {
    dump >/dev/null
    python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("resource-id", "").endswith("/overlay_layer"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        w, h = x1 - x0, y1 - y0
        s = min(w / 720.0, h / 1280.0)
        cw, ch = 720 * s, 1280 * s
        left, top = x0 + (w - cw) / 2, y0 + (h - ch) / 2
        print(int(left + cw * 0.5), int(top + ch * 0.35))
        break
PY
}
editor_state() {
    dump >/dev/null
    python3 - /tmp/ui.xml <<'PY'
import sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
eds = [n for n in root.iter("node") if n.get("class", "").endswith("EditText")]
print("editors=%d focused=%s bounds=%s" % (len(eds), any(n.get("focused") == "true" for n in eds),
      ",".join(n.get("bounds") for n in eds)))
PY
}
report() { note "$1: $(editor_state) $(kbd_state)"; shot "$1"; list_ui "$1"; }
dtap() { adb shell "input tap $1 $2 & sleep 0.12; input tap $1 $2"; }

adb logcat -c
fresh 0
XY=$(hello_xy); note "hello at $XY"
shot a0_open
dtap $XY; settle 5
report a1_double_tap_words
adb shell input tap $XY; settle 4
report a2_then_tap_words
adb shell input text "abc"; settle 3
report a3_typed

fresh 0
XY=$(hello_xy)
hold $XY 1000; settle 5
report b1_hold_words
adb shell input tap $XY; settle 4
report b2_then_tap_words

fresh 0
tl_tap text 2
tl_double text
report c1_double_tap_bar
XY=$(hello_xy)
adb shell input tap $XY; settle 4
report c2_then_tap_words

fresh 0
tl_hold text; got_it
report d1_hold_bar
XY=$(hello_xy)
adb shell input tap $XY; settle 4
report d2_then_tap_words

adb logcat -d | grep -E "TextOverlayLayer|attachToBox|TextEdit" | tail -80 > "$OUT/text_log.txt"
cat "$OUT/real.txt"
echo "--- log"; tail -40 "$OUT/text_log.txt"
