# Interrupted in the middle of bringing pictures in and of making an export (12-23).
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
open_room() { adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle "${1:-12}"; }
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || echo "RESULT FAIL no add-layer button"; settle 2; }
layers() { dump "$1"; grep -o 'tap to paint on it' /tmp/ui.xml | wc -l | tr -d ' '; }
crashes() { adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -300 > "$OUT/logcat-jb.txt"
  grep -E "Process: $PKG" "$OUT/logcat-jb.txt" && echo "RESULT FAIL crashed" || echo "no crash"; }
trap 'adb shell "cmd uimode night no; rm -f /data/local/tmp/jb_fill_TEST.bin" >/dev/null 2>&1; adb shell input keyevent 224 >/dev/null 2>&1' EXIT
FILES="/sdcard/Android/data/$PKG/files"
python3 - <<'PY'
import struct, zlib, random
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
w, h = 3000, 4000
for k in range(3):
    row = b"\x00" + bytes(random.Random(k).randrange(256) for _ in range(w * 3))
    open("/tmp/big%d.png" % k, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(row * h, 1)) + chunk(b"IEND", b""))
PY
adb shell mkdir -p "$FILES"; for k in 0 1 2; do adb push /tmp/big$k.png "$FILES/big$k.png" >/dev/null; done
import_three() { adb shell am force-stop "$PKG"; settle 2; adb logcat -c
  adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_test_import big0.png,big1.png,big2.png >/dev/null
  for i in $(seq 1 60); do adb logcat -d | grep -q "JoyBrushPage" && break; settle 1; done; }
placed() { adb logcat -d | grep -o "placed [0-9]* of [0-9]* pictures" | tail -1; }
base() { adb shell am force-stop "$PKG"; open_room 15; layers "$1"; }

# the control: how many layers a whole import adds
b=$(base base0); import_three; settle 25; a=$(layers done0); shot 0_imported; echo "STEP import-whole layers $b -> $a ($(placed))"

# screen off in the middle
b=$(base base1); import_three; adb shell input keyevent 223; settle 20; adb shell input keyevent 224; adb shell wm dismiss-keyguard; settle 8
a=$(layers done1); shot 1_import_screenoff; echo "STEP import-screenoff layers $b -> $a ($(placed))"

# dark mode in the middle
b=$(base base2); import_three; adb shell cmd uimode night yes; settle 25; a=$(layers done2); shot 2_import_dark; adb shell cmd uimode night no
echo "STEP import-dark layers $b -> $a ($(placed))"

# killed in the middle: what was there before must still be there, and the pictures whole or not at all
b=$(base base3); import_three; key 3; settle 1; adb shell am kill $PKG; settle 3; open_room 15
a=$(layers done3); shot 3_import_killed; echo "STEP import-killed layers $b -> $a"
[ "$a" -ge "$b" ] || echo "RESULT FAIL kill mid-import lost layers"

# an export, left in the middle by Back
open_room 3
exported() { adb shell 'find /storage/emulated/0/ -name "*.psd" 2>/dev/null | while read -r f; do ls -l "$f"; done' | tr -d '\r'; }
open_export() { tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; tap_text "Export…"; settle 3; }
export_psd() { open_export; tap_text "This board"; settle 2; tap_text "Export as Photoshop (PSD)"; settle 5; tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"; }
adb shell pm enable com.android.documentsui >/dev/null 2>&1
export_psd
# Back only once the picker has gone and the room is in front again: that is the middle of the export.
for i in $(seq 1 40); do adb shell dumpsys window | grep mCurrentFocus | grep -q JoyBrushActivity && break; sleep 0.3; done
key 4; shot 4_export_back; dump export_back; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "export|closes" || echo "RESULT NOTE no words seen after Back"
# A many-layered PSD is slow on a software GPU: wait for the file to fill, and say how long it took.
t0=$SECONDS; for i in $(seq 1 36); do settle 5; exported | grep -q . && ! exported | grep -q " 0 " && break; done
echo "STEP export filled after $((SECONDS - t0)) s more"; settle 10; shot 5_export_after; echo "-- files"; exported | tee "$OUT/psd.txt"
grep -q . "$OUT/psd.txt" && ! grep -q " 0 " "$OUT/psd.txt" && echo "RESULT PASS export finished" || echo "RESULT FAIL export missing or empty"
crashes
