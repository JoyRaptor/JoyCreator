# A full phone, then Home, then Android closes the app (12-23): are the marks made while it was full still there?
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
open_room() { adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle "${1:-12}"; }
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || echo "RESULT FAIL no add-layer button"; settle 2; }
layers() { dump "$1"; grep -o 'tap to paint on it' /tmp/ui.xml | wc -l | tr -d ' '; }
crashes() { adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -300 > "$OUT/logcat-jb.txt"
  grep -E "Process: $PKG" "$OUT/logcat-jb.txt" && echo "RESULT FAIL crashed" || echo "no crash"; }
trap 'adb shell rm -f /data/local/tmp/jb_fill_TEST.bin >/dev/null 2>&1' EXIT
jb=/sdcard/Android/data/$PKG/files/joybrush
adb shell am force-stop "$PKG"; open_room 15
add_layer; settle 25
space() { echo "-- space $1: $(adb shell df -k /data | tail -1 | awk '{print $4}') K free on /data, $(adb shell df -k $jb | tail -1 | awk '{print $4}') K at the drawing"; }
adb shell mount | grep -E " /data | /storage/emulated | /mnt/runtime/write/emulated " | tr -d '\r'
space before-fill
echo "-- after one save"; adb shell ls -l $jb | tr -d '\r'
free=$(adb shell df -k /data | tr -d '\r' | tail -1 | awk '{print $4}')
fill=/data/local/tmp/jb_fill_TEST.bin
adb shell "fallocate -l $((free - 100))K $fill" || ADB_TIMEOUT=300 adb shell "dd if=/dev/zero of=$fill bs=1048576 count=$((free / 1024)) 2>&1 | tail -2"
space filled
open_room 3; add_layer; before=$(layers before); shot 1_full_drawn
space drawn
key 3; settle 25; space after-home; adb shell ls -l $jb | tr -d '\r'; adb shell am kill $PKG; settle 3
echo "-- after Home and the kill"; adb shell ls -l $jb | tr -d '\r'
adb shell rm -f $fill
open_room 15; shot 2_reopened; after=$(layers after)
echo "STEP full-home-kill layers $before -> $after"
[ "$before" = "$after" ] && echo "RESULT PASS nothing lost" || echo "RESULT FAIL marks lost on a full phone ($before -> $after)"
crashes
