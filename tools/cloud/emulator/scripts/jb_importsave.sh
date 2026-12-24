# Pictures brought in are in the file at once, not only at the next quiet autosave (12-23).
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
open_room() { adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle "${1:-12}"; }
layers() { dump "$1"; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers" >/dev/null; settle 3; dump "$1"; }; grep -o 'tap to paint on it' /tmp/ui.xml | wc -l | tr -d ' '; }
trap 'adb shell input keyevent 224 >/dev/null 2>&1' EXIT
FILES="/sdcard/Android/data/$PKG/files"
python3 - <<'PY'
import struct, zlib, random
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
w, h = 600, 800
for k in range(3):
    row = b"\x00" + bytes(random.Random(k).randrange(256) for _ in range(w * 3))
    open("/tmp/pic%d.png" % k, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(row * h, 1)) + chunk(b"IEND", b""))
PY
adb shell mkdir -p "$FILES"; for k in 0 1 2; do adb push /tmp/pic$k.png "$FILES/pic$k.png" >/dev/null; done
import_three() { adb shell am force-stop "$PKG"; settle 2; adb logcat -c
  adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_test_import pic0.png,pic1.png,pic2.png >/dev/null; }
wait_placed() { for i in $(seq 1 60); do adb logcat -d | grep -q "placed [0-9]* of" && break; settle 1; done; }
# What the save did after the pictures landed, with times.
saves_after() { adb logcat -d -v time | sed -n '/placed [0-9]* of/,$p' | grep -E "placed [0-9]* of|JoyBrushSave|save asked" | cut -c7-200 | sed 's/^/   /'; }
# Ended with no pause at all, ten seconds after the pictures land (a crash, or Android in a hurry): the save itself takes up
# to 6 s on this emulator, and the quiet autosave does not begin until 15.
end_and_count() { adb shell am force-stop "$PKG"; settle 2; open_room 15; layers "$1"; }

adb shell am force-stop "$PKG"; open_room 15; b=$(layers base0)
import_three; wait_placed; settle 10; saves_after; a=$(end_and_count done0); shot 0_after_end
echo "STEP import-then-end layers $b -> $a"
[ "$a" = "$((b + 3))" ] && echo "RESULT PASS pictures kept" || echo "RESULT FAIL pictures lost ($b -> $a)"

# The screen goes off while they are being brought in, comes back, and the app is ended soon after.
b=$a; import_three; settle 1; adb shell input keyevent 223; settle 20; adb shell input keyevent 224; adb shell wm dismiss-keyguard; wait_placed; settle 10; saves_after
a=$(end_and_count done1); shot 1_after_screenoff
echo "STEP screenoff-then-end layers $b -> $a"
[ "$a" = "$((b + 3))" ] && echo "RESULT PASS pictures kept after screen off" || echo "RESULT FAIL pictures lost after screen off ($b -> $a)"
adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -200 > "$OUT/logcat-jb.txt"
grep -E "Process: $PKG" "$OUT/logcat-jb.txt" && echo "RESULT FAIL crashed" || echo "no crash"
