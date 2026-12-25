# JoyBrush closed in the middle of an export (12-24): Android's save screen has already made the file under the chosen name.
#   K1  the next time JoyBrush opens, the empty or cut-off file is gone and the person is told which export to make again
#   K2  the same export left alone arrives whole, and is still there after the app is closed and opened again
#   K3  the drawing itself is as it was
. "$HERE_LIB/lib_app.sh"
result() { echo "$1" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"
ROOM="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"
psds() { adb shell 'find /storage/emulated/0/Download /storage/emulated/0/Documents -name "*.psd*" -exec ls -l {} \; 2>/dev/null' | tr -d '\r'; }
export_psd() {   # up to the moment Save is pressed on Android's own save screen
    tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; tap_text "Export…"; settle 3
    shot "$1_menu"; tap_text "Export as Photoshop"; settle 6
    shot "$1_save_screen"; dump "$1_save_screen"
    tap_text "=SAVE" || tap_text "=Save" || tap_text "Save"
}
adb shell svc power stayon true
# a page with a lot in it, so the export takes a while
python3 - /tmp/photo.png <<'PY'
import os, struct, sys, zlib
w, h = 2400, 1800
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
rows = b"".join(b"\x00" + os.urandom(w * 3) for _ in range(h))
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows, 1)) + chunk(b"IEND", b""))
PY
adb shell mkdir -p "$FILES"; adb push /tmp/photo.png "$FILES/killed_photo.png" >/dev/null
adb logcat -G 4M; adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity" --es jb_test_picture killed_photo.png >/dev/null
for i in $(seq 1 30); do settle 2; adb logcat -d | grep -q "JoyBrushPage: page" && break; done
settle 25; shot drawing
adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1
echo "before: $(psds)"
export_psd killed
for i in 1 2 3 4 5 6 7 8 9 10; do [ -n "$(psds)" ] && break; sleep 1; done
sleep 1; adb shell "kill -9 \$(pidof $PKG)"; settle 2
cut="$(psds)"; echo "after the kill: $cut"
[ -n "$cut" ] && echo "a file was left by the kill" || result "FAIL the kill left no file: nothing was tried"
adb logcat -c
adb shell am start -n "$ROOM" >/dev/null
for i in $(seq 1 12); do settle 1; dump; grep -q "finished" /tmp/ui.xml && { cp /tmp/ui.xml "$OUT/ui_told.xml"; break; }; done
shot told
left="$(psds)"; echo "after opening again: $left"
if [ -z "$left" ]; then result "PASS K1 the cut-off file is gone"; else result "FAIL K1 still there: $left"; fi
settle 20; shot drawing_again
export_psd whole
last=""; for i in $(seq 1 60); do settle 2; now="$(psds)"; adb logcat -d | grep -q "Photoshop file exported" && break; [ -n "$now" ] && [ "$now" = "$last" ] && [ "$(echo "$now" | awk '{print $5}')" != 0 ] && break; last="$now"; done
settle 3; shot whole_done; now="$(psds)"; echo "whole: $now"
adb shell "kill -9 \$(pidof $PKG)"; settle 2; adb shell am start -n "$ROOM" >/dev/null; settle 15; shot opened_last
size=$(echo "$now" | awk '{print $5}')
if [ "${size:-0}" -gt 1000000 ] && [ "$(psds)" = "$now" ]; then result "PASS K2 a whole export stays ($size bytes)"; else result "FAIL K2 before '$now' after '$(psds)'"; fi
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
[ -s "$OUT/crash.txt" ] && result "FAIL crashed"
cat "$OUT/result.txt"; ! grep -q FAIL "$OUT/result.txt"
