# EVD-q / EVD-p (12-17): a plain New and a photo-size export.
#   Q1  a plain New makes a screen-size drawing at once: JoyBrush opens with no size pop-up
#   Q2  the sizes are one step away: the Files menu's "New at size…" row and a hold on the Library's New card
#   P1  a drawing from a 4000 x 3000 photo keeps the photo's size (it was made 3344 x 2508)
#   P2  Export as JPEG of that drawing is a 4000 x 3000 JPEG in the Joy Creator folder (it was 3344 x 2508)
. "$HERE_LIB/lib_app.sh"
result() { echo "$1" | tee -a "$OUT/result.txt"; }
words() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-60}"; }
jpgs() { adb shell 'find /storage/emulated/0/Documents/ -name "*.jpg" 2>/dev/null'; }
FILES="/sdcard/Android/data/$PKG/files"
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"
LIB="$PKG/cc.joycreator.joybrush.android.library.DrawingsActivity"
fresh() { adb shell am force-stop "$PKG"; settle 2; adb logcat -c; }
pagelog() { adb logcat -d | grep -E "JoyBrushPage|JoyBrushImport|JoyBrushExport|FATAL|AndroidRuntime" ; }
open_files() { tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3

# a 4000 x 3000 photo: orange, with a blue 200 x 200 square in its bottom-right corner
python3 - /tmp/photo.png <<'PY'
import struct, sys, zlib
w, h = 4000, 3000
plain = b"\x00" + bytes([255, 140, 0]) * w
corner = b"\x00" + bytes([255, 140, 0]) * (w - 200) + bytes([20, 40, 220]) * 200
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(plain * (h - 200) + corner * 200)) + chunk(b"IEND", b""))
PY
adb shell mkdir -p "$FILES"; adb push /tmp/photo.png "$FILES/evdp_photo.png" >/dev/null

# ---- Q1. a plain New: a screen-size drawing at once
fresh
adb shell am start -n "$NEW" >/dev/null
for i in 1 2 3 4 5 6 7 8 9 10; do settle 2; pagelog | grep -q "JoyBrushPage: page" && break; done
settle 3
shot 10_plain_new
words 10_plain_new > "$OUT/q1_words.txt"; pagelog > "$OUT/q1_log.txt"; cat "$OUT/q1_log.txt"
if grep -q "JoyBrushPage: page" "$OUT/q1_log.txt" && ! grep -q "Screen size" "$OUT/q1_words.txt"; then
    result "PASS Q1 a plain New opens a drawing at once ($(grep -o 'page [0-9]*x[0-9]*' "$OUT/q1_log.txt" | head -1)), no size pop-up"
else result "FAIL Q1 a plain New: drawing opened? $(grep -c 'JoyBrushPage: page' "$OUT/q1_log.txt"); pop-up words: $(grep -c 'Screen size' "$OUT/q1_words.txt")"; fi

# ---- Q2. the sizes one step away: Files > New at size…, and a hold on the Library's New card
open_files
shot 11_files_menu
words 11_files_menu 80 > "$OUT/q2_files_words.txt"; cat "$OUT/q2_files_words.txt"
tap_text "New at size" >/dev/null; settle 4
for i in 1 2 3; do rm -f /tmp/ui.xml; words 12_at_size > "$OUT/q2_at_size_words.txt"; grep -q "Screen size" "$OUT/q2_at_size_words.txt" && break; settle 2; done
shot 12_at_size
if grep -q "New drawing" "$OUT/q2_files_words.txt" && grep -q "Screen size" "$OUT/q2_at_size_words.txt" && grep -q "A4 print" "$OUT/q2_at_size_words.txt"; then
    result "PASS Q2 the Files menu has New drawing and New at size…, which offers the sizes"
else result "FAIL Q2 Files > New at size… (menu: $(grep -c 'New at size' "$OUT/q2_files_words.txt"); sizes: $(grep -c 'Screen size' "$OUT/q2_at_size_words.txt"))"; fi
key 4; settle 2
fresh
adb shell am start -n "$LIB" >/dev/null; settle 6
shot 13_library
hold_text "New drawing" 1200; settle 4
for i in 1 2 3; do rm -f /tmp/ui.xml; words 14_library_hold > "$OUT/q2_hold_words.txt"; grep -q "Screen size" "$OUT/q2_hold_words.txt" && break; settle 2; done
shot 14_library_hold
grep -q "Screen size" "$OUT/q2_hold_words.txt" && result "PASS Q2 a hold on the Library's New card offers the sizes" \
    || result "FAIL Q2 a hold on the Library's New card showed no sizes"
key 4; settle 2

# ---- P1. a drawing from a 4000 x 3000 photo keeps its size
fresh
adb shell am start -n "$NEW" --es jb_test_picture evdp_photo.png >/dev/null
for i in $(seq 1 20); do settle 2; pagelog | grep -q "JoyBrushPage: page" && break; done
settle 4
shot 20_photo_page
pagelog > "$OUT/p1_log.txt"; cat "$OUT/p1_log.txt"
grep -q "JoyBrushPage: page 4000x3000" "$OUT/p1_log.txt" && result "PASS P1 a drawing from a 4000 x 3000 photo is a 4000 x 3000 page" \
    || result "FAIL P1 the photo page is $(grep -o 'page [0-9]*x[0-9]*' "$OUT/p1_log.txt" | head -1) (wanted 4000x3000)"

# ---- P2. Export as JPEG: a 4000 x 3000 JPEG in the Joy Creator folder
before=$(jpgs)
open_files; tap_text "Export…"; settle 3
shot 21_export_menu
tap_text "Export as JPEG"
for i in $(seq 1 60); do settle 2; adb logcat -d | grep -q -E "exported into the folder:|JoyBrushExport.*(fail|refus|could not)" && break; done
settle 2
shot 22_exported
adb logcat -d | grep -E "JoyBrushExport|ExportNotice|FATAL|OutOfMemory" > "$OUT/p2_log.txt"; cat "$OUT/p2_log.txt"
after=$(jpgs)
new=$(diff <(echo "$before") <(echo "$after") | grep '^>' | sed 's/^> //' | head -1 | tr -d '\r')
size="none"
if [ -n "$new" ]; then
    adb pull "$new" /tmp/export.jpg >/dev/null
    size=$(python3 - /tmp/export.jpg <<'PY'
import struct, sys
d = open(sys.argv[1], "rb").read(); i = 2
while i < len(d):
    if d[i] != 0xFF: i += 1; continue
    m = d[i + 1]
    if m in (0xC0, 0xC1, 0xC2):
        h, w = struct.unpack(">HH", d[i + 5:i + 9]); print(f"{w}x{h}"); break
    i += 2 + struct.unpack(">H", d[i + 2:i + 4])[0]
PY
)
fi
echo "new jpg: '$new' size $size"
[ "$size" = "4000x3000" ] && result "PASS P2 Export as JPEG of the photo drawing is a 4000 x 3000 JPEG in the folder ($new)" \
    || result "FAIL P2 the exported JPEG is '$size' (wanted 4000x3000; file '$new')"

c=$(cat "$OUT"/*_log.txt | grep -c "FATAL EXCEPTION")
[ "$c" -eq 0 ] && result "PASS no crash in any step" || result "FAIL $c crashes (see the *_log.txt files)"
cat "$OUT/result.txt"
