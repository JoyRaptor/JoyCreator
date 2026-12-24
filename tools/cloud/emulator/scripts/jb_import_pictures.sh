# EVD-a / EVD-b / EVD-d / EVD-e (12-17): pictures into JoyBrush.
# Test pictures (plain colours, so the screen can be read for them) go into the app's files folder and are brought in
# by the debug extras, which call the same code the system picker's answer does (the picker itself is not scripted).
#   C  a new drawing from a photo: the page takes the photo's size, the photo shows
#   A  one picture onto the open drawing: on a new layer, selected; a finger drag moves it like paint
#   B  three at once: three layers, lying side by side (not one pile in the middle)
#   E  Paste a picture: a picture link on the clipboard, pasted onto a new layer
#   D  "New at size…" (the pop-up) offers the sizes, and Square makes a 2048 x 2048 page
. "$HERE_LIB/lib_app.sh"
result() { echo "$1" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"
JB="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"

# solid <path> <w> <h> <r> <g> <b>: an opaque one-colour PNG
solid() {
    python3 - "$@" <<'PY'
import struct, sys, zlib
p, w, h, r, g, b = sys.argv[1], *map(int, sys.argv[2:])
row = b"\x00" + bytes([r, g, b]) * w
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(p, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY
}

# colour <shot.png> <r> <g> <b>: "count cx cy minx miny" of the screen's pixels within 40 of that colour (every 2nd pixel)
cat > /tmp/colour.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read()
tr, tg, tb = map(int, sys.argv[2:5])
pos, idat, w = 8, b"", 0
while pos < len(data):
    n, t = struct.unpack(">I4s", data[pos:pos + 8]); d = data[pos + 8:pos + 8 + n]
    if t == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", d[:10])
    if t == b"IDAT": idat += d
    pos += 12 + n
bpp = {2: 3, 6: 4}[ctype]
raw = zlib.decompress(idat); stride = w * bpp
prev = bytearray(stride); count = sx = sy = 0; i = 0; mx = my = 10**9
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
    prev = line
    if y % 2: continue
    for x in range(0, w, 2):
        o = x * bpp
        if abs(line[o] - tr) < 40 and abs(line[o + 1] - tg) < 40 and abs(line[o + 2] - tb) < 40:
            count += 1; sx += x; sy += y; mx = min(mx, x); my = min(my, y)
print(count * 4, sx // max(count, 1), sy // max(count, 1), mx, my)
PY
colour() { python3 /tmp/colour.py "$@"; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }
logs() { adb logcat -d | grep -E "JoyBrushImport|JoyBrushPage|FATAL EXCEPTION|AndroidRuntime" ; }
fresh_start() { adb shell am force-stop "$PKG"; settle 2; adb logcat -c; }

solid /tmp/photo.png 1600 1200 255 140 0
solid /tmp/red.png 1200 900 220 20 20
solid /tmp/green.png 900 1200 20 200 20
solid /tmp/blue.png 800 800 20 40 220
solid /tmp/magenta.png 1000 600 220 20 220
solid /tmp/cyan.png 600 600 20 200 220
adb shell mkdir -p "$FILES"
for f in photo red green blue magenta cyan; do adb push /tmp/$f.png "$FILES/$f.png" >/dev/null; done
adb shell ls -l "$FILES" | tee "$OUT/files.txt"

# ---- C. a new drawing from a photo
fresh_start
adb shell am start -n "$NEW" --es jb_test_picture photo.png >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 3
shot 10_from_photo
logs > "$OUT/c_log.txt"; cat "$OUT/c_log.txt"
adb logcat -d | grep -iE "joybrush|beta|AndroidRuntime|GLThread|art  " > "$OUT/c_full.txt"
read n cx cy cx0 cy0 <<< "$(colour "$(last_shot)" 255 140 0)"
# EVD-d: a page bigger than the screen opens fitted, so the whole photo shows (1600 wide on a 1080 screen)
if grep -q "new drawing from a picture: 1600x1200" "$OUT/c_log.txt" && grep -q "JoyBrushPage: page 1600x1200" "$OUT/c_log.txt" && [ "$n" -gt 100000 ]; then
    result "PASS C new drawing from a photo: page 1600x1200, photo on screen ($n orange px, from x=$cx0)"
    # fitted: the photo's 1600 px fit in the screen's width, so it starts near the left edge and none is cut off
    if [ "$cx0" -lt 120 ] && [ "$n" -gt 600000 ]; then result "PASS C the whole photo shows: the page opened fitted to the screen"
    else result "FAIL C the page did not open fitted (orange from x=$cx0, $n px)"; fi
else result "FAIL C new drawing from a photo (orange px $n; see c_log.txt)"; fi

# ---- A. one picture onto the open drawing, then moved by a finger
fresh_start
adb shell am start -n "$JB" --es jb_test_import red.png >/dev/null
settle 14
shot 20_one_picture
logs > "$OUT/a_log.txt"; cat "$OUT/a_log.txt"
read rn rx ry rx0 ry0 <<< "$(colour "$(last_shot)" 220 20 20)"
read on ox oy ox0 oy0 <<< "$(colour "$(last_shot)" 255 140 0)"
if grep -q "placed 1 of 1 pictures" "$OUT/a_log.txt" && [ "$rn" -gt 50000 ]; then
    result "PASS A one picture on a new layer ($rn red px at $rx,$ry; the photo below still shows $on orange px)"
else result "FAIL A one picture (red px $rn; see a_log.txt)"; fi
dump a_selected; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 > "$OUT/a_selected_words.txt"
swipe "$rx" "$ry" $((rx + 150)) $((ry + 220)) 900
settle 4
shot 21_dragged
# the picture's top-left corner (the page's edge may cut off its far side once it moves)
read mn mx my mx0 my0 <<< "$(colour "$(last_shot)" 220 20 20)"
dx=$((mx0 - rx0)); dy=$((my0 - ry0))
if [ "$mn" -gt 50000 ] && [ "$dx" -ge 75 ] && [ "$dx" -le 200 ] && [ "$dy" -ge 110 ] && [ "$dy" -le 290 ]; then
    result "PASS A the picture moves like paint: a finger drag of 150,220 moved it $dx,$dy"
else result "FAIL A drag: the red moved $dx,$dy (wanted about 150,220; $mn red px)"; fi

# ---- B. three pictures at once: three layers, side by side
fresh_start
adb shell am start -n "$JB" --es jb_test_import "green.png,blue.png,magenta.png" >/dev/null
settle 16
shot 30_three_pictures
logs > "$OUT/b_log.txt"; cat "$OUT/b_log.txt"
read gn gx gy _x0 _y0 <<< "$(colour "$(last_shot)" 20 200 20)"
read bn bx by _x0 _y0 <<< "$(colour "$(last_shot)" 20 40 220)"
read pn px py _x0 _y0 <<< "$(colour "$(last_shot)" 220 20 220)"
layers=$(grep -o 'on layer [^ ]*' "$OUT/b_log.txt" | sort -u | wc -l)
far() { python3 -c "import math,sys; a=list(map(int,sys.argv[1:])); print(int(math.hypot(a[0]-a[2],a[1]-a[3])))" "$@"; }
d1=$(far $gx $gy $bx $by); d2=$(far $gx $gy $px $py); d3=$(far $bx $by $px $py)
echo "green $gn at $gx,$gy  blue $bn at $bx,$by  magenta $pn at $px,$py  apart $d1 $d2 $d3  layers $layers"
if grep -q "placed 3 of 3 pictures" "$OUT/b_log.txt" && [ "$layers" -eq 3 ] && [ "$gn" -gt 5000 ] && [ "$bn" -gt 5000 ] && [ "$pn" -gt 5000 ] \
   && [ "$d1" -gt 150 ] && [ "$d2" -gt 150 ] && [ "$d3" -gt 150 ]; then
    result "PASS B three pictures on three layers, side by side (centres $d1 / $d2 / $d3 px apart)"
else result "FAIL B three pictures (layers $layers; px $gn $bn $pn; apart $d1 $d2 $d3)"; fi

# ---- E. Paste a picture from the clipboard
fresh_start
adb shell am start -n "$JB" --es jb_test_clip cyan.png >/dev/null
settle 14
shot 40_pasted
logs > "$OUT/e_log.txt"; cat "$OUT/e_log.txt"
read cn cxx cyy _x0 _y0 <<< "$(colour "$(last_shot)" 20 200 220)"
if grep -q "placed 1 of 1 pictures" "$OUT/e_log.txt" && [ "$cn" -gt 5000 ]; then
    result "PASS E a picture on the clipboard pasted onto a new layer ($cn cyan px)"
else result "FAIL E paste (cyan px $cn; see e_log.txt)"; fi

# ---- D. New drawing offers sizes; Square makes a 2048 x 2048 page
fresh_start
adb shell am start -n "$NEW" --ez cc.joycreator.joybrush.extra.ASK_SIZE true >/dev/null
settle 5
shot 50_new_drawing_sizes
# uiautomator can miss a screen that keeps moving (Joybot): an empty dump leaves the last one in /tmp/ui.xml, so retry
for i in 1 2 3; do rm -f /tmp/ui.xml; dump d_sizes; grep -q "New drawing" /tmp/ui.xml 2>/dev/null && break; settle 2; done
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 | tee "$OUT/d_words.txt"
ok=1; for w in "Screen size" "From a photo" "Square" "Wide" "Tall" "A4 print"; do grep -q "$w" "$OUT/d_words.txt" || { ok=0; echo "missing: $w"; }; done
[ $ok -eq 1 ] && result "PASS D the New drawing pop-up offers screen, photo, square, wide, tall and A4" || result "FAIL D the pop-up's sizes (see d_words.txt)"
tap_text "Square"
settle 14
shot 51_square
logs > "$OUT/d_log.txt"; cat "$OUT/d_log.txt"
grep -q "JoyBrushPage: page 2048x2048" "$OUT/d_log.txt" && result "PASS D Square opens a 2048 x 2048 page" || result "FAIL D Square: no 2048x2048 page (see d_log.txt)"

c=$(cat "$OUT"/*_log.txt | grep -c "FATAL EXCEPTION")
[ "$c" -eq 0 ] && result "PASS no crash in any step" || result "FAIL $c crashes (see the *_log.txt files)"
cat "$OUT/result.txt"
