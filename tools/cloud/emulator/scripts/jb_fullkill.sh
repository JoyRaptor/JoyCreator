# A full phone, then Home, then Android closes the app (12-23): are the marks made while it was full still there?
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
open_room() { adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle "${1:-12}"; }
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || echo "RESULT FAIL no add-layer button"; settle 2; }
layers() { dump "$1"; grep -o 'tap to paint on it' /tmp/ui.xml | wc -l | tr -d ' '; }
crashes() { adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -300 > "$OUT/logcat-jb.txt"
  grep -E "Process: $PKG" "$OUT/logcat-jb.txt" && echo "RESULT FAIL crashed" || echo "no crash"; }
fill=/data/data/$PKG/files/jb_fill_TEST.bin
trap 'adb shell run-as $PKG rm -f $fill >/dev/null 2>&1' EXIT
jb=/sdcard/Android/data/$PKG/files/joybrush
# A drawing of some size: a near-empty one is under 1 KB and fits in whatever few blocks a full phone still turns up,
# so it would be saved with or without the reserve. One picture of noise, which does not pack down.
python3 - <<'PY'
import os, struct, zlib
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
w, h = 1500, 2000
rows = b"".join(b"\x00" + os.urandom(w * 3) for _ in range(h))
open("/tmp/big.png", "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(rows, 1)) + chunk(b"IEND", b""))
PY
files=/sdcard/Android/data/$PKG/files
adb shell am force-stop "$PKG"; adb shell mkdir -p "$files"; adb push /tmp/big.png "$files/big.png" >/dev/null
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_test_import big.png >/dev/null; settle 30
add_layer; settle 25
space() { echo "-- space $1: $(adb shell run-as $PKG df -k $jb | tail -1 | awk '{print $4}') K free to an app, $(adb shell df -k $jb | tail -1 | awk '{print $4}') K to the system"; }
adb shell mount | grep -E " /data | /storage/emulated | /mnt/runtime/write/emulated " | tr -d '\r'
space before-fill
echo "-- after one save"; adb shell ls -l $jb | tr -d '\r'
# Filled by writing as an app until it is refused: the most another app could do. Android keeps a margin apps cannot
# touch, so filling as the system (as this walk first did) goes further than a full phone ever does.
ADB_TIMEOUT=600 adb shell "run-as $PKG dd if=/dev/zero of=$fill bs=1048576 2>&1 | tail -2"
space filled
open_room 3; add_layer; before=$(layers before); shot 1_full_drawn
space drawn
key 3; settle 25; space after-home; adb shell ls -l $jb | tr -d '\r'; adb shell am kill $PKG; settle 3
echo "-- after Home and the kill"; adb shell ls -l $jb | tr -d '\r'
adb shell run-as $PKG rm -f $fill
open_room 15; shot 2_reopened; after=$(layers after)
echo "STEP full-home-kill layers $before -> $after"
[ "$before" = "$after" ] && echo "RESULT PASS nothing lost" || echo "RESULT FAIL marks lost on a full phone ($before -> $after)"
crashes
