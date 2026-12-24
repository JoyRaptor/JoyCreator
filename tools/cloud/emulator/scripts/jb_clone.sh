# GOTO-e (12-17): clone and heal on a photo. A new drawing from a photo: left half orange, right half blue, a black spot in
# the orange. The stamp button on the strip:
#   A Clone: long-press the blue (the source), then brush across the orange: blue appears where the brush went
#   B one Undo puts the orange back
#   C Spot heal (from the button's settings): a tap on the black spot turns it orange
# Fails on a build without GOTO-e (no stamp button).
result() { echo "$1" | tee -a "$OUT/result.txt"; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }
FILES="/sdcard/Android/data/$PKG/files"
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"

python3 - /tmp/halves.png <<'PY'
import struct, sys, zlib
w, h = 1600, 1200
rows = b""
for y in range(h):
    row = bytearray(b"\x00")
    for x in range(w):
        if 390 <= x < 410 and 590 <= y < 610: row += bytes([0, 0, 0])            # the spot (20 px: inside one spot-heal dab)
        elif x < w // 2: row += bytes([255, 140, 0])
        else: row += bytes([20, 60, 230])
    rows += bytes(row)
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))
PY

# find <png> r g b: "n cx cy" of pixels within 40 of the colour (every 3rd pixel)
cat > /tmp/find.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read(); want = list(map(int, sys.argv[2:5]))
box = list(map(int, sys.argv[5:9])) if len(sys.argv) >= 9 else None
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
x0, y0, x1, y1 = box if box else (120, 120, w, h - 200)
n = sx = sy = 0
for y in range(y0, y1, 3):
    for x in range(x0, x1, 3):
        o = x * bpp
        if all(abs(rows[y][o + k] - want[k]) <= 40 for k in range(3)): n += 1; sx += x; sy += y
print(n, sx // max(n, 1), sy // max(n, 1))
PY
find() { python3 /tmp/find.py "$@"; }

adb shell mkdir -p "$FILES"; adb push /tmp/halves.png "$FILES/halves.png" >/dev/null
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$NEW" --es jb_test_picture halves.png >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 4
shot photo
read on ocx ocy <<< "$(find "$(last_shot)" 255 140 0)"
read bn bcx bcy <<< "$(find "$(last_shot)" 20 60 230)"
read kn kcx kcy <<< "$(find "$(last_shot)" 0 0 0 $((ocx - 200)) $((ocy - 200)) $((ocx + 200)) $((ocy + 200)))"
echo "orange $on at $ocx,$ocy  blue $bn at $bcx,$bcy  spot $kn at $kcx,$kcy"

echo "== A. Clone: long-press the blue, brush across the orange"
tap_text "Clone and heal" >/dev/null 2>&1 || echo "no stamp button"
settle 2; shot clone_in_hand; list clone_in_hand 30
button=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Clone and heal")
adb shell input swipe $bcx $((bcy - 150)) $bcx $((bcy - 150)) 1200; settle 2     # long-press: the source
shot source_set
ay=$((ocy - 150))
adb shell input swipe $((ocx - 120)) $ay $((ocx + 60)) $ay 900; settle 6          # brush across the orange
shot after_clone
read cn ccx ccy <<< "$(find "$(last_shot)" 20 60 230 $((ocx - 160)) $((ay - 40)) $((ocx + 100)) $((ay + 40)))"
echo "blue in the orange after clone: $cn px"
if [ "$button" != "0" ] && [ "$cn" -gt 150 ]; then result "A clone copied the blue into the orange ($cn px): PASS"
else result "A clone (button $button, blue in orange $cn px): FAIL"; fi

echo "== B. one Undo"
tap_text "Undo" >/dev/null 2>&1 || echo "no Undo"
settle 4; shot after_undo
read un _x _y <<< "$(find "$(last_shot)" 20 60 230 $((ocx - 160)) $((ay - 40)) $((ocx + 100)) $((ay + 40)))"
[ "$cn" -gt 150 ] && [ "$un" -lt 10 ] && result "B one Undo takes the stroke back ($cn -> $un blue px): PASS" || result "B undo ($cn -> $un blue px): FAIL"

echo "== C. Spot heal the black spot"
hold_text "Clone and heal" 1100 >/dev/null 2>&1 || echo "no stamp button to hold"
settle 2; shot clone_settings; list clone_settings 40
tap_text "Spot heal" >/dev/null 2>&1 || echo "no Spot heal pill"
settle 1
adb shell input keyevent KEYCODE_BACK; settle 2
tap $kcx $kcy; settle 6
shot after_spot
read sn _x _y <<< "$(find "$(last_shot)" 0 0 0 $((kcx - 40)) $((kcy - 40)) $((kcx + 40)) $((kcy + 40)))"
read son _x _y <<< "$(find "$(last_shot)" 255 140 0 $((kcx - 20)) $((kcy - 20)) $((kcx + 20)) $((kcy + 20)))"
echo "spot: black $kn -> $sn, orange over it $son"
[ "$kn" -gt 5 ] && [ "$sn" -lt 3 ] && [ "$son" -gt 10 ] && result "C spot heal took the spot away ($kn -> $sn black px): PASS" || result "C spot heal (black $kn -> $sn, orange $son): FAIL"

adb logcat -d | grep -A6 "FATAL EXCEPTION" | head -12 | tee "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "no crash: FAIL" || result "no crash: PASS"
echo "script done"
