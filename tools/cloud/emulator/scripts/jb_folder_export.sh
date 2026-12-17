# EVD-f / LIB-x1 (12-17): a JoyBrush export goes straight into the Joy Creator folder, with no save screen, and the
# finished notice offers Look / Show in Library. Unticking "Save into the Joy Creator folder" brings the save screen
# back (the control: the check can see a save screen when one opens).
. "$HERE_LIB/lib_app.sh"
result() { echo "$1" | tee -a "$OUT/result.txt"; }
top() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
words() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-60}"; }
jpgs() { adb shell 'find /storage/emulated/0/Documents/ -name "*.jpg" 2>/dev/null'; }
FILES="/sdcard/Android/data/$PKG/files"
JB="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3

# a drawing with something on it: one picture brought in by the test extra
python3 - /tmp/red.png <<'PY'
import struct, sys, zlib
w, h = 800, 600
row = b"\x00" + bytes([220, 20, 20]) * w
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY
adb shell mkdir -p "$FILES"; adb push /tmp/red.png "$FILES/red.png" >/dev/null
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$JB" --es jb_test_import red.png >/dev/null
settle 14
shot 10_drawing
before=$(jpgs); echo "$before" > "$OUT/jpgs_before.txt"

open_export() { tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; tap_text "Export…"; settle 3; }

# ---- 1. straight into the folder
open_export
shot 20_export_menu
words 20_export_menu 70 > "$OUT/menu_words.txt"; cat "$OUT/menu_words.txt"
grep -q "☑  Save into the Joy Creator folder" "$OUT/menu_words.txt" && result "PASS the Export menu says exports save into the Joy Creator folder" \
    || result "FAIL the Export menu has no ticked 'Save into the Joy Creator folder'"
tap_text "Export as JPEG"
for i in 1 2 3 4 5 6; do
    settle 1; shot "21_after_$i"; words "21_after_$i" 40 >> "$OUT/after_words.txt"; top >> "$OUT/after_top.txt"
done
sort -u "$OUT/after_words.txt" -o "$OUT/after_words.txt"; cat "$OUT/after_words.txt"; cat "$OUT/after_top.txt"
adb logcat -d | grep -E "JoyBrushExport|ExportNotice|LibraryArrivals|FATAL" > "$OUT/log_folder.txt"; cat "$OUT/log_folder.txt"
after=$(jpgs); echo "$after" > "$OUT/jpgs_after.txt"
new=$(diff <(echo "$before") <(echo "$after") | grep '^>' | sed 's/^> //')
if grep -qi "documentsui" "$OUT/after_top.txt"; then result "FAIL a save screen opened (folder export should need none)"
else result "PASS no save screen and no chooser opened"; fi
if grep -q "exported into the folder:" "$OUT/log_folder.txt" && [ -n "$new" ]; then
    result "PASS the JPEG landed in the Joy Creator folder: $new"
else result "FAIL no new JPEG in the folder (log: $(grep -c exported "$OUT/log_folder.txt") lines; new: '$new')"; fi
grep -q "Show in Library" "$OUT/after_words.txt" && result "PASS the notice offers Show in Library" || result "FAIL no Show in Library on the notice"
grep -q -E "Look|Watch" "$OUT/after_words.txt" && result "PASS the notice offers Look" || result "FAIL no Look on the notice"
grep -q "FATAL" "$OUT/log_folder.txt" && result "FAIL a crash (see log_folder.txt)"

# ---- 2. control: unticked, the save screen comes back
open_export
tap_text "Save into the Joy Creator folder"; settle 3
shot 30_unticked
words 30_unticked 70 | grep -i "joy creator folder" | tee "$OUT/unticked_words.txt"
tap_text "Export as JPEG"; settle 6
shot 31_save_screen
top | tee "$OUT/control_top.txt"
grep -qi "documentsui" "$OUT/control_top.txt" && result "PASS control: unticked, Android's save screen opens (Save elsewhere still works)" \
    || result "FAIL control: unticked, no save screen opened"
key 4; settle 2
cat "$OUT/result.txt"
