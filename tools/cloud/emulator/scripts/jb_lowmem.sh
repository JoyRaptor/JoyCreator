# A small phone (2 GB, 256 MB an app; profile phonelow) and big pictures (12-23): it may shrink them or say no, never close.
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
FILES="/sdcard/Android/data/$PKG/files"
# The emulator hands a large-heap app 512 MB whatever the profile asks; a 3 GB phone often gives 256. On the small
# profile (2 GB) set it and restart Android's apps; on any other the same cases run at the phone's own memory.
if [ "$(adb shell grep MemTotal /proc/meminfo | tr -dc 0-9)" -lt 2500000 ]; then
adb shell "setprop dalvik.vm.heapsize 256m; stop; start" ; settle 10
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell pm path $PKG >/dev/null 2>&1 && break; settle 2; done
settle 30; adb shell input keyevent 82; adb shell wm dismiss-keyguard
fi
for p in dalvik.vm.heapsize dalvik.vm.heapgrowthlimit; do echo "-- $p = $(adb shell getprop $p | tr -d '\r')"; done
adb shell grep MemTotal /proc/meminfo | tr -d '\r'
python3 - <<'PY'
import struct, zlib, random
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
def png(path, w, h, seed):
    # 64 different noisy rows, repeated: decodes to the full size in memory, small to push.
    rows = [b"\x00" + bytes(random.Random(seed * 100 + k).getrandbits(8) for _ in range(w * 3)) for k in range(64)]
    c = zlib.compressobj(1)
    data = b"".join(c.compress(rows[y % 64]) for y in range(h)) + c.flush()
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", data) + chunk(b"IEND", b""))
png("/tmp/p12.png", 4000, 3000, 1)
png("/tmp/p48.png", 8000, 6000, 2)
for k in range(10): png("/tmp/t%d.png" % k, 4000, 3000, 3 + k)
# A 6000 x 8000 Photoshop file, flat and uncompressed.
with open("/tmp/big.psd", "wb") as f:
    f.write(b"8BPS" + struct.pack(">H6xHIIHH", 1, 3, 8000, 6000, 8, 3) + struct.pack(">III", 0, 0, 0) + struct.pack(">H", 0))
    for _ in range(3 * 80): f.write(b"\x80" * (600000))
PY
adb shell mkdir -p "$FILES"; for f in p12.png p48.png big.psd t0.png t1.png t2.png t3.png t4.png t5.png t6.png t7.png t8.png t9.png; do adb push /tmp/$f "$FILES/$f" >/dev/null || echo "RESULT FAIL could not push $f"; done
ten=t0.png,t1.png,t2.png,t3.png,t4.png,t5.png,t6.png,t7.png,t8.png,t9.png
pid() { adb shell pidof $PKG | tr -d '\r'; }
layers() { dump "$1"; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers" >/dev/null; settle 3; dump "$1"; }; grep -o 'tap to paint on it' /tmp/ui.xml | wc -l | tr -d ' '; }
exports() { adb shell 'find /storage/emulated/0/ -name "*psd*" -type f ! -path "*/files/big.psd" -exec stat -c "%n %y %s" {} \; 2>/dev/null' | tr -d '\r'; }
pngs() { adb shell 'find /storage/emulated/0/Download /storage/emulated/0/Pictures -name "*.png" -type f -exec stat -c "%n %y %s" {} \; 2>/dev/null' | tr -d '\r'; }
psd() { tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; tap_text "Export…"; settle 3; tap_text "This board"; settle 2; tap_text "Export as Photoshop (PSD)"; settle 6; tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"; settle 25; }
adb shell pm enable com.android.documentsui >/dev/null 2>&1
# What a person does next with it: a mark, a layer, undo, export; the app must be the same one, still running.
then_use() { name=$1; p=$(pid); shot "${name}_in"
  [ -n "$p" ] || { echo "RESULT FAIL $name closed by itself while bringing it in"; return; }
  adb shell input swipe 300 700 700 1300 400; settle 2
  n=$(layers "${name}_a"); tap_text "Add a layer above" >/dev/null; settle 4; m=$(layers "${name}_b")
  tap_text "=Undo" >/dev/null; settle 4; u=$(layers "${name}_c")
  adb logcat -d -v time > "$OUT/logcat-${name}-in.txt"; adb logcat -c 2>/dev/null; before=$(exports); psd; after=$(exports); shot "${name}_out"
  layered=no; [ "$after" != "$before" ] && layered=yes
  adb logcat -d | grep -q "shown as plain words:.*too little memory" && layered="${layered}, said too little memory"
  # a page from a photo must also save as a flat picture, from the export sheet
  case $name in new_12mp|new_48mp)
    before=$(pngs); tap_text "Joybot"; settle 3; tap_text "Files:" || tap_text "Files"; settle 2; tap_text "Export…"; settle 3; tap_text "This board"; settle 2
    tap_text "Choose a format" || tap_text "Export  "; settle 4; tap_text "=Export" || tap_text "Export Board"; settle 6; tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"; settle 30; flat=$(pngs); shot "${name}_png"
    [ "$flat" != "$before" ] && echo "RESULT PASS ${name} png written" || echo "RESULT FAIL ${name} no png"; echo "$flat" | sed "s/^/   /";; esac
  echo "STEP $name layers $n -> $m -> $u, psd written: $layered"
  if [ "$(pid)" != "$p" ]; then echo "RESULT FAIL $name closed by itself"
  elif [ "$layered" = no ]; then echo "RESULT FAIL $name no export and no word about it"
  else echo "RESULT PASS $name"; fi; }
note() { adb logcat -d -v time > "$OUT/logcat-$1.txt"; adb logcat -d | grep -E "JoyBrushImport|OutOfMemory|lowmemorykiller|FATAL|am_proc_died|ran out|placed " | grep -v "folder brushes" | tail -8; }
room() { echo "=== room $1"; adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity" >/dev/null; settle 15
  adb shell am force-stop "$PKG"; adb logcat -c
  adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_test_import "$2" >/dev/null; settle "$3"; then_use "room_$1"; note "room_$1"; }
fresh() { echo "=== new-from $1"; adb shell am force-stop "$PKG"; adb logcat -c
  adb shell am start -n "$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity" --es jb_test_picture "$2" >/dev/null; settle "$3"; then_use "new_$1"; note "new_$1"; }
room 12mp p12.png 30
room 48mp p48.png 35
room ten $ten 60
room psd big.psd 25
fresh 12mp p12.png 30
fresh 48mp p48.png 40
echo "=== new-from psd"; adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity" --es jb_test_picture big.psd >/dev/null; settle 3; shot new_psd_said; settle 20
adb logcat -d | grep -q "FATAL EXCEPTION" && echo "RESULT FAIL new_psd crashed" || echo "RESULT PASS new_psd refused, nothing crashed"; note new_psd
adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime|OutOfMemory|lowmemory" | tail -400 > "$OUT/logcat-jb.txt"
echo "-- files written:"; exports | sed "s/^/   /"
