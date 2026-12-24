# GOTO-b / GOTO-c (12-17): photo adjustments and Distort on a brought-in picture.
# A two-tone grey picture (left 100, right 160) comes in through the debug import (the same code the picker's answer
# runs); it lands on its own layer, selected. Then:
#   B1 More > Adjust colour shows the photo sliders (Contrast, Shadows, Midtones, Highlights, Temperature, Tint)
#   B2 Contrast to the right: the dark half darker, the light half lighter; one Undo puts both back
#   B3 Temperature to the right: grey turns warm (red above blue); one Undo puts it back
#   C1 More > Distort corners, then a drag on the box's top-left corner moves that corner alone: the picture's top-left
#      edge moves in, its bottom-right edge stays (an ordinary corner drag scales about the centre and moves both)
# Fails on a build without GOTO-b/c: no photo sliders, no Distort row.
result() { echo "$1" | tee -a "$OUT/result.txt"; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-60}; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }
FILES="/sdcard/Android/data/$PKG/files"
JB="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"

python3 - /tmp/twotone.png <<'PY'
import struct, sys, zlib
w, h = 800, 600
row = b"\x00" + bytes([100, 100, 100]) * (w // 2) + bytes([160, 160, 160]) * (w // 2)
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY

# grey <shot.png> lo hi: bounding box "n minx miny maxx maxy cxl cyl cxr" of pixels whose r,g,b are all within lo..hi and
# within 12 of each other (greys only), every 2nd pixel; and the mean rgb of the left / right halves of that box
cat > /tmp/grey.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read()
lo, hi = int(sys.argv[2]), int(sys.argv[3])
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
n = 0; mx = my = 10**9; Mx = My = -1
fixed = list(map(int, sys.argv[4:8])) if len(sys.argv) >= 8 else None
for y in ([] if fixed else range(120, h - 200, 2)):
    for x in range(120, w, 2):
        o = x * bpp; r, g, b = rows[y][o], rows[y][o + 1], rows[y][o + 2]
        if lo <= r <= hi and lo <= g <= hi and lo <= b <= hi and max(r, g, b) - min(r, g, b) <= 40:
            n += 1; mx = min(mx, x); my = min(my, y); Mx = max(Mx, x); My = max(My, y)
def mean(x0, x1):
    s = [0, 0, 0]; k = 0
    cy = (my + My) // 2
    for y in range(cy - 20, cy + 20, 2):
        for x in range(x0, x1, 2):
            o = x * bpp; s[0] += rows[y][o]; s[1] += rows[y][o + 1]; s[2] += rows[y][o + 2]; k += 1
    return [v // max(k, 1) for v in s]
if fixed: mx, my, Mx, My = fixed; n = 1
if n == 0: print("0 0 0 0 0 0 0 0 0 0 0 0"); sys.exit()
q = (Mx - mx) // 4
L = mean(mx + q // 2, mx + q); R = mean(Mx - q, Mx - q // 2)
print(n * 4, mx, my, Mx, My, *L, *R)
PY
grey() { python3 /tmp/grey.py "$@"; }

python3 - /tmp/page.png <<'PY'
import struct, sys, zlib
w, h = 1600, 1200
row = b"\x00" + bytes([255, 140, 0]) * w
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"
adb shell mkdir -p "$FILES"; adb push /tmp/twotone.png "$FILES/twotone.png" >/dev/null; adb push /tmp/page.png "$FILES/page.png" >/dev/null
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
# an orange photo page, fitted to the screen (so the picture brought in next lands where it can be seen)
adb shell am start -n "$NEW" --es jb_test_picture page.png >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 4
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$JB" --es jb_test_import twotone.png >/dev/null
settle 14
shot picture_in; list picture_in 40
read n0 x0 y0 X0 Y0 lr0 lg0 lb0 rr0 rg0 rb0 <<< "$(grey "$(last_shot)" 60 200)"
echo "picture: $n0 px box $x0,$y0..$X0,$Y0 left $lr0,$lg0,$lb0 right $rr0,$rg0,$rb0"

slide() {   # slide <needle> <fraction 0..1>: drag that slider from its middle to the fraction of its width
    dump
    python3 - "$1" "$2" <<'PY' > /tmp/slide.txt
import re, sys, xml.etree.ElementTree as ET
needle, frac = sys.argv[1].lower(), float(sys.argv[2])
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if n.get("class", "").endswith("SeekBar") and needle in (n.get("content-desc", "") + n.get("text", "")).lower():
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        cy = (y0 + y1) // 2; pad = 30
        print((x0 + x1) // 2, cy, int(x0 + pad + (x1 - x0 - 2 * pad) * frac), cy); break
PY
    if [ -s /tmp/slide.txt ]; then read a b c d < /tmp/slide.txt; swipe $a $b $c $d 900; echo "slid $1 $a,$b -> $c,$d"; return 0; fi
    echo "no slider $1"; return 1
}
open_more() { tap_text "More actions for the selected paint" >/dev/null || echo "no More button"; settle 2; }

echo "== B1. Adjust colour shows the photo sliders"
open_more; shot more_menu; list more_menu 40
tap_text "Adjust colour" >/dev/null || echo "no Adjust colour row"
settle 2; shot adjust_panel; list adjust_panel 60
got=0; for w in "Contrast:" "Shadows (levels" "Midtones (levels" "Highlights (levels" "Temperature:" "Tint:"; do
    [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$w")" != "0" ] && got=$((got + 1)); done
[ "$got" -eq 6 ] && result "B1 photo sliders shown (6/6): PASS" || result "B1 photo sliders shown ($got/6): FAIL"

# the picture's box on screen: rows and columns with at least 40 pixels that are neither the orange page nor white paper
# (thin guide lines and the box's handles do not count); then the mean colour of the middle of its left and right halves;
# px <png> x y: one pixel's r g b
cat > /tmp/box.py <<'PY'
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
def rgb(x, y): o = x * bpp; return rows[y][o], rows[y][o + 1], rows[y][o + 2]
if sys.argv[2] == "px":
    print(*rgb(int(sys.argv[3]), int(sys.argv[4]))); sys.exit()
def picture(x, y):
    r, g, b = rgb(x, y)
    page = r > 225 and 120 <= g <= 230 and r - b > 50   # the orange page, also faded toward the paper ("dim the rest")
    return not page and min(r, g, b) < 235
cols = [0] * w
for y in range(120, h - 200, 2):
    for x in range(100, w, 2):
        if picture(x, y): cols[x] += 1
xs = [x for x in range(w) if cols[x] >= 60]
if not xs: print("0 0 0 0 0 0 0 0 0 0"); sys.exit()
x0, x1 = min(xs), max(xs)
need = 0.6 * (x1 - x0) / 2
ys = [y for y in range(120, h - 200, 2) if sum(1 for x in range(x0, x1, 2) if picture(x, y)) >= need]
if not ys: print("0 0 0 0 0 0 0 0 0 0"); sys.exit()
runs = [[ys[0]]]                                  # the tallest unbroken run of rows: a page edge or a shadow is one row
for y in ys[1:]:
    if y - runs[-1][-1] <= 4: runs[-1].append(y)
    else: runs.append([y])
run = max(runs, key=len)
y0, y1 = run[0], run[-1]
def mean(a, b):
    s = [0, 0, 0]; k = 0; cy = (y0 + y1) // 2
    for y in range(cy - 20, cy + 20, 2):
        for x in range(a, b, 2):
            for j, v in enumerate(rgb(x, y)): s[j] += v
            k += 1
    return [v // max(k, 1) for v in s]
q = (x1 - x0) // 4
print(x0, y0, x1, y1, *mean(x0 + q // 2, x0 + q), *mean(x1 - q, x1 - q // 2))
PY
box() { python3 /tmp/box.py "$1" box; }
px() { python3 /tmp/box.py "$1" px "$2" "$3"; }
read x0 y0 X0 Y0 lr0 lg0 lb0 rr0 rg0 rb0 <<< "$(box "$OUT/01_picture_in.png")"
echo "picture box $x0,$y0..$X0,$Y0 left $lr0 right $rr0"

echo "== B2. Contrast up (the pop-up closed by Back, so the whole picture shows)"
slide "Contrast:" 0.95; settle 4
adb shell input keyevent KEYCODE_BACK; settle 2   # Back closes a menu first; a tap on the paper would end the selection
shot after_contrast
read _a _b _c _d lr1 lg1 lb1 rr1 rg1 rb1 <<< "$(box "$(last_shot)")"
python3 - "$lr0" "$rr0" "$lr1" "$rr1" <<'PY' | tee -a "$OUT/result.txt"
import sys
l0, r0, l1, r1 = map(int, sys.argv[1:])
print("B2 contrast: dark %d -> %d, light %d -> %d: %s" % (l0, l1, r0, r1, "PASS" if l1 <= l0 - 15 and r1 >= r0 + 15 else "FAIL"))
PY

echo "== B3. Temperature warm (on top of the contrast: the selection stays up)"
open_more; tap_text "Adjust colour" >/dev/null || echo "no Adjust colour row"; settle 2
slide "Temperature:" 0.98; settle 4
adb shell input keyevent KEYCODE_BACK; settle 2
shot after_warm
read _a _b _c _d lr3 lg3 lb3 rr3 rg3 rb3 <<< "$(box "$(last_shot)")"
python3 - "$rr3" "$rg3" "$rb3" <<'PY' | tee -a "$OUT/result.txt"
import sys
r, g, b = map(int, sys.argv[1:])
print("B3 warmer: light half r %d g %d b %d: %s" % (r, g, b, "PASS" if r >= b + 25 else "FAIL"))
PY

echo "== C1. Distort: drag the top-left corner alone"
open_more; shot more_menu_2; list more_menu_2 40
tap_text "Distort corners" >/dev/null || echo "no Distort row"
settle 2; shot distort_on
sample() { echo "$(px "$(last_shot)" $((x0 + 25)) $((y0 + 25)))|$(px "$(last_shot)" $((X0 - 25)) $((y0 + 25)))|$(px "$(last_shot)" $((x0 + 25)) $((Y0 - 25)))"; }
before=$(sample)
swipe $x0 $y0 $((x0 + 160)) $((y0 + 120)) 1200; settle 5
shot after_distort
after=$(sample)
echo "top-left | top-right | bottom-left before: $before  after: $after"
python3 - "$before" "$after" <<'PY' | tee -a "$OUT/result.txt"
import sys
def parse(s): return [list(map(int, p.split())) for p in s.split("|")]
b, a = parse(sys.argv[1]), parse(sys.argv[2])
orange = lambda c: c[0] > 225 and 120 <= c[1] <= 230 and c[0] - c[2] > 50   # the page, also faded toward the paper while selected
uncovered = not orange(b[0]) and orange(a[0])
kept = all(not orange(c) for c in a[1:])
print("C1 distort: the dragged corner's place shows the page (%s), the other corners stay (%s): %s" % (uncovered, kept, "PASS" if uncovered and kept else "FAIL"))
PY

echo "== D. three Undos: distort, warmth, contrast, each one step"
for k in 1 2 3; do tap_text "Undo" >/dev/null || echo "no Undo"; settle 4; done
shot after_undos
read _a _b _c _d lr2 lg2 lb2 rr2 rg2 rb2 <<< "$(box "$(last_shot)")"
python3 - "$lr0" "$rr0" "$lr2" "$rr2" <<'PY' | tee -a "$OUT/result.txt"
import sys
l0, r0, l2, r2 = map(int, sys.argv[1:])
print("D three undos: %d/%d back to %d/%d: %s" % (l2, r2, l0, r0, "PASS" if abs(l2 - l0) <= 3 and abs(r2 - r0) <= 3 else "FAIL"))
PY

adb logcat -d | grep -A6 "FATAL EXCEPTION" | head -12 | tee "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "no crash: FAIL" || result "no crash: PASS"
echo "script done"
