# GOTO-d (12-17): editable text. Text button > type "Joy" > Plain letters > Place: the words go on a text layer of their
# own ("T Joy"). Text again on that layer opens "Change the words"; "Joy" -> "Hello there" redraws the layer (the dark
# letters keep their size, so there is more ink, on two lines when one is wider than the screen); one Undo brings "Joy" back. Fails on a build without GOTO-d (no Plain / Keep editable / Change).
result() { echo "$1" | tee -a "$OUT/result.txt"; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }
count() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1"; }

# dark <png>: "n minx maxx" of near-black pixels (letters in the default black brush) in the canvas area, every 2nd pixel
cat > /tmp/dark.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read()
pos, idat = 8, b""
while pos < len(data):
    n, t = struct.unpack(">I4s", data[pos:pos + 8]); d = data[pos + 8:pos + 8 + n]
    if t == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", d[:10])
    if t == b"IDAT": idat += d
    pos += 12 + n
bpp = {2: 3, 6: 4}[ctype]
raw = zlib.decompress(idat); stride = w * bpp
rows = []; prev = bytearray(stride); i = 0
for y in range(h):
    f = raw[i]; line = bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
    for x in range(stride):
        a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
        if f == 1: line[x] = (line[x] + a) & 255
        elif f == 2: line[x] = (line[x] + b) & 255
        elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
        elif f == 4:
            pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
            line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    rows.append(line); prev = line
n = 0; mx = 10**9; Mx = -1
for y in range(h // 4, 3 * h // 4, 2):
    for x in range(140, w - 140, 2):
        o = x * bpp
        if rows[y][o] < 50 and rows[y][o + 1] < 50 and rows[y][o + 2] < 50:
            n += 1; mx = min(mx, x); Mx = max(Mx, x)
print(n, mx if n else 0, Mx if n else 0)
PY
dark() { python3 /tmp/dark.py "$@"; }
type_words() {   # clear the words field and type $1 (spaces as %s)
    dump; python3 - <<'PY' > /tmp/field.txt
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if n.get("class", "").endswith("EditText"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
    if [ -s /tmp/field.txt ]; then read fx fy < /tmp/field.txt; tap $fx $fy; settle 1; fi
    adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 20); do adb shell input keyevent KEYCODE_DEL; done
    # word by word, with a pause: the emulator's keyboard drops letters from one long burst
    first=1
    for w in $(echo "$1" | sed 's/%s/ /g'); do
        [ $first = 1 ] || adb shell input keyevent KEYCODE_SPACE
        first=0; adb shell input text "$w"; settle 1
    done
    dump; echo "the words field holds: $(python3 - <<'PY'
import xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if n.get("class", "").endswith("EditText"): print(n.get("text")); break
PY
)"
}

adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
shot start
echo "== A. Text: Joy, Plain, kept editable"
tap_text "Text: type words" >/dev/null 2>&1 || echo "no Text button"
settle 3; list dialog 50
plain=$(count "Plain letters"); keep=$(count "Keep the words editable")
type_words "Joy"
tap_text "Plain letters" >/dev/null 2>&1   # Plain is the first choice; a tap keeps it
adb shell input keyevent KEYCODE_BACK; settle 1   # the keyboard down
shot dialog_filled; list dialog_filled 50
tap_text "=Place" >/dev/null 2>&1 || echo "no Place"   # exact: the words field's description says "to place"
settle 6; shot after_place
read n1 a1 b1 <<< "$(dark "$(last_shot)")"
echo "after place: $n1 dark px, x $a1..$b1"
tap 540 1950; settle 3   # put the words down (a tap on empty paper ends the selection)
shot placed
read n1 a1 b1 <<< "$(dark "$(last_shot)")"   # the words alone, without the box's row of actions
echo "words put down: $n1 dark px, x $a1..$b1"
tap_text "=Layers" >/dev/null 2>&1 || echo "no Layers button"   # by label: a status bar can push the top bar down
settle 3; list layers 40; layer=$(count "T Joy")
[ "$(count "=Layers")" != "0" ] && tap_text "=Layers" >/dev/null 2>&1; settle 2   # close the layers the way they opened (Back could leave the app)
if [ "$plain" != "0" ] && [ "$keep" != "0" ] && [ "$n1" -gt 200 ] && [ "$layer" != "0" ]; then
    result "A words on a text layer of their own (\"T Joy\", $n1 dark px): PASS"
else result "A words on a text layer (plain chip $plain, keep tick $keep, dark $n1, layer row $layer): FAIL"; fi

echo "== B. Text again on that layer changes the words"
tap_text "Text: type words" >/dev/null 2>&1 || echo "no Text button"
settle 4; list change_dialog 50
title=$(count "Change the words")
type_words "Hello%sthere"
adb shell input keyevent KEYCODE_BACK; settle 1
tap_text "=Change" >/dev/null 2>&1 || echo "no Change button"   # exact: the title is "Change the words"
settle 6; shot after_change
read n2 a2 b2 <<< "$(dark "$(last_shot)")"
echo "after change: $n2 dark px, x $a2..$b2 (was $a1..$b1)"
w1=$((b1 - a1)); w2=$((b2 - a2))
mid=$(( (a2 + b2) / 2 - (a1 + b1) / 2 ))   # the new words stand where the old ones did
if [ "$title" != "0" ] && [ "$n2" -gt $((n1 * 3 / 2)) ] && [ "${mid#-}" -le 40 ]; then
    result "B the words changed in place (ink $n1 -> $n2, width $w1 -> $w2 px, middle moved $mid px): PASS"
else result "B change the words (title $title, ink $n1 -> $n2, width $w1 -> $w2, middle moved $mid px): FAIL"; fi

echo "== C. one Undo brings Joy back"
tap_text "Undo" >/dev/null 2>&1 || echo "no Undo"
settle 5; shot after_undo
read n3 a3 b3 <<< "$(dark "$(last_shot)")"
w3=$((b3 - a3))
python3 - "$w1" "$w3" <<'PY' | tee -a "$OUT/result.txt"
import sys
w1, w3 = map(int, sys.argv[1:])
print("C one undo: width %d back to %d: %s" % (w3, w1, "PASS" if w1 > 0 and abs(w3 - w1) <= max(12, w1 // 10) else "FAIL"))
PY

adb logcat -d | grep -A6 "FATAL EXCEPTION" | head -12 | tee "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "no crash: FAIL" || result "no crash: PASS"
echo "script done"
