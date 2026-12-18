# GOTO-a (12-17): gradient fill with the paint bucket.
#   A  holding the bucket opens its settings (Solid / Linear / Radial, colours, what it fills)
#   B  Linear + Whole layer: a drag across the page lays a ramp, colour 1 where it started, the last colour where it lifted
#   C  one Undo takes the whole gradient back
#   D  Radial: a drag out from the middle; the middle is colour 1, far out the last colour
#   E  Solid again: a drag moves the page and paints nothing (the old bucket kept)
# Fails on a build without GOTO-a: holding the bucket opens nothing, so A and every later check fail.
result() { echo "$1" | tee -a "$OUT/result.txt"; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }

# px <shot.png> x,y ...: "r g b" for each point (the screen's own pixels)
cat > /tmp/px.py <<'PY'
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
for p in sys.argv[2:]:
    x, y = map(int, p.split(","))
    o = x * bpp
    print(rows[y][o], rows[y][o + 1], rows[y][o + 2])
PY
lum() { python3 /tmp/px.py "$@" | awk '{ printf "%d ", 0.2126*$1 + 0.7152*$2 + 0.0722*$3 }'; }

adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
shot start; list start 30

# The page: sample along a row a third of the way down, inside the canvas and clear of the tool strip.
Y=900; XS=300; XM=600; XE=900
echo "== A. hold the bucket"
hold_text "Paint bucket" 1200; settle 3; shot bucket_settings; list bucket_settings 40
if [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "straight gradient")" != "0" ]; then result "A settings open: PASS"; else result "A settings open: FAIL (no Linear choice after holding the bucket)"; fi

echo "== B. Linear, whole layer, drag left to right"
tap_text "straight gradient" >/dev/null || echo "no Linear pill"
settle 2; shot linear_chosen
tap_text "whole page of this layer" >/dev/null || echo "no Whole layer pill"
settle 2; shot whole_layer_chosen; list whole_layer_chosen 40
tap 950 1900; settle 2      # a tap outside closes the pop-up (the scrim eats it, nothing fills)
shot settings_closed
BEFORE=$(lum "$(last_shot)" $XS,$Y $XM,$Y $XE,$Y); echo "before: $BEFORE"
swipe $XS $Y $XE $Y 900; settle 5
shot after_linear
AFTER=$(lum "$(last_shot)" $XS,$Y $XM,$Y $XE,$Y); echo "after: $AFTER"
TOP=$(lum "$(last_shot)" $XM,500); BOTTOM=$(lum "$(last_shot)" $XM,1500); echo "same column top/bottom: $TOP / $BOTTOM"
python3 - "$BEFORE" "$AFTER" "$TOP" "$BOTTOM" <<'PY' | tee -a "$OUT/result.txt"
import sys
b = list(map(int, sys.argv[1].split())); a = list(map(int, sys.argv[2].split()))
top, bottom = int(sys.argv[3]), int(sys.argv[4])
ramp = abs(a[0] - a[2]) >= 60 and min(a[0], a[2]) - 8 <= a[1] <= max(a[0], a[2]) + 8
changed = abs(a[0] - b[0]) >= 30 or abs(a[2] - b[2]) >= 30
flat_column = abs(top - bottom) <= 12
print("B linear ramp start/middle/end %s (was %s), column top/bottom %d/%d: %s" % (a, b, top, bottom,
      "PASS" if ramp and changed and flat_column else "FAIL"))
PY

echo "== C. one Undo"
tap_text "Undo" >/dev/null || echo "no Undo button"
settle 4; shot after_undo
UNDONE=$(lum "$(last_shot)" $XS,$Y $XM,$Y $XE,$Y); echo "undone: $UNDONE"
python3 - "$BEFORE" "$UNDONE" <<'PY' | tee -a "$OUT/result.txt"
import sys
b = list(map(int, sys.argv[1].split())); u = list(map(int, sys.argv[2].split()))
print("C one undo back to the paper %s vs %s: %s" % (u, b, "PASS" if all(abs(x - y) <= 6 for x, y in zip(u, b)) else "FAIL"))
PY

echo "== D. Radial, from the middle out"
hold_text "Paint bucket" 1200; settle 3
tap_text "round gradient" >/dev/null || echo "no Radial pill"
settle 2; shot radial_chosen
tap 950 1900; settle 2
CX=540; CY=1100
swipe $CX $CY $((CX + 350)) $CY 900; settle 5
shot after_radial
R=$(lum "$(last_shot)" $CX,$CY $((CX + 175)),$CY $CX,$((CY - 175)) $((CX + 420)),$((CY + 300))); echo "radial centre/right/up/far: $R"
python3 - "$R" <<'PY' | tee -a "$OUT/result.txt"
import sys
c, r, u, f = map(int, sys.argv[1].split())
ok = abs(c - f) >= 60 and abs(r - u) <= 12 and min(c, f) - 8 <= r <= max(c, f) + 8
print("D radial centre %d, half way right %d / up %d, far %d: %s" % (c, r, u, f, "PASS" if ok else "FAIL"))
PY
tap_text "Undo" >/dev/null; settle 3

echo "== E. Solid again: a drag paints nothing"
hold_text "Paint bucket" 1200; settle 3
tap_text "one colour: tap inside" >/dev/null || echo "no Solid pill"
settle 2; tap 950 1900; settle 2
shot solid_before
S0=$(lum "$(last_shot)" $XS,1300 $XE,1300)
swipe $XS 1300 $XE 1300 600; settle 4
shot solid_after_drag
S1=$(lum "$(last_shot)" $XS,1300 $XE,1300)
python3 - "$S0" "$S1" <<'PY' | tee -a "$OUT/result.txt"
import sys
a = list(map(int, sys.argv[1].split())); b = list(map(int, sys.argv[2].split()))
print("E solid bucket drag paints nothing %s -> %s: %s" % (a, b, "PASS" if abs(b[0] - b[1]) <= 12 else "FAIL"))
PY

adb logcat -d | grep -A6 "FATAL EXCEPTION" | head -12 | tee "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "no crash: FAIL" || result "no crash: PASS"
echo "script done"
