# Interrupted at the worst moment (12-23): dark mode, text size, a smaller window, screen off, a call, killed in the
# background, a full phone. Each step changes the drawing just before (a new layer: the software GPU paints blank), then
# looks that the layers are all still there and that the room was never built again.
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
restore() {
  adb shell "cmd uimode night no; settings put system font_scale 1.0; wm size reset; rm -f /data/local/tmp/jb_fill_TEST.bin" >/dev/null 2>&1
  adb shell input keyevent 224 >/dev/null 2>&1; adb shell wm dismiss-keyguard >/dev/null 2>&1
}
trap restore EXIT
size=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}
open_room() { adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle "${1:-12}"; }
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || echo "RESULT FAIL no add-layer button ($1)"; settle 2; }
layers() { dump "$1"; grep -o 'content-desc="Layer [0-9]* — tap' /tmp/ui.xml | wc -l | tr -d ' '; }
rebuilt() { adb logcat -b events -d | grep -c "relaunch.*JoyBrushActivity" | tr -d '\r'; }
# step <name> <what interrupts> <how it ends>
step() {
  open_room 3; add_layer "$1"; before=$(layers "$1_before"); n=$(rebuilt)
  eval "$2"; settle 5; eval "$3"; settle 8
  shot "$1"; after=$(layers "$1_after")
  echo "STEP $1 layers $before -> $after rebuilt $(( $(rebuilt) - n ))"
  [ "$before" = "$after" ] || echo "RESULT FAIL $1 lost layers ($before -> $after)"
}

adb shell am force-stop "$PKG"; open_room 15
step dark 'adb shell cmd uimode night yes' 'adb shell cmd uimode night no'
step textsize 'adb shell settings put system font_scale 1.3' 'adb shell settings put system font_scale 1.0'
step smallwindow 'adb shell wm size ${W}x$((H / 2))' 'adb shell wm size reset'
step screenoff 'adb shell input keyevent 223' 'adb shell input keyevent 224; adb shell wm dismiss-keyguard'
step call 'adb emu gsm call 5550100 >/dev/null' 'adb emu gsm cancel 5550100 >/dev/null; open_room 3'
step killed 'key 3; sleep 4; adb shell am kill $PKG' 'open_room 15'

# A full phone: fill the storage, change the drawing, wait for the save, then make room again.
open_room 3
free=$(adb shell df -k /data | tr -d '\r' | tail -1 | awk '{print $4}')
fill=/data/local/tmp/jb_fill_TEST.bin
adb shell "fallocate -l $((free - 200))K $fill" || ADB_TIMEOUT=300 adb shell "dd if=/dev/zero of=$fill bs=1048576 count=$((free / 1024)) 2>&1 | tail -2"
adb shell df -k /data | tail -1
add_layer full; settle 20; shot full_banner; dump full_banner
full=$(layers full_before)
key 4; settle 4; shot full_leaving; dump full_leaving
tap_text "=Stay" || echo "RESULT NOTE no Stay button on leaving"
adb shell rm -f /data/local/tmp/jb_fill_TEST.bin
settle 25; shot full_freed; dump full_freed
adb shell am force-stop "$PKG"; open_room 15; shot full_reopened; after=$(layers full_after)
echo "STEP full layers $full -> $after"
[ "$full" = "$after" ] || echo "RESULT FAIL full phone lost layers ($full -> $after)"

adb logcat -d -v time | grep -E "JoyBrush|FATAL|AndroidRuntime" | tail -300 > "$OUT/interrupt-logcat.txt"
# Only ours: other apps on the emulator fall over when the storage is full.
grep -E "Process: $PKG" "$OUT/interrupt-logcat.txt" && echo "RESULT FAIL crashed" || echo "no crash"
