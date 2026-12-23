# The words a person reads near and over the biggest a drawing file can be (BIG-2), on screen, with the bounds brought
# within reach of a one-stroke drawing (bench steps "limits" and "openroom").
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
room() {  # parts nearly
    adb shell am force-stop "$PKG" >/dev/null 2>&1
    adb shell "am start -n $PKG/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench band0 --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 --es jb_bench_then 'wait 3000;limits $1 $2;openroom'" >/dev/null
    sleep 25
}
# The software GPU paints blank in the live room, so the change made to the drawing is a new layer.
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || echo "RESULT FAIL no add-layer button"; settle 3; }
banner_shots() { local i; settle 10; for i in 1 2 3 4 5 6 7 8; do settle 1; shot "$1_$i"; dump "$1_$i"; done; }
size=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}

room 65534 0
shot room
add_layer
banner_shots nearly

adb shell "rm -rf /sdcard/Android/data/$PKG/files/joybrush/current.joybrush* /sdcard/Android/data/$PKG/files/joybrush/recent"
room 1 0.9
add_layer
banner_shots refused
key KEYCODE_BACK
settle 3
shot leaving
dump leaving
adb logcat -d -v time | grep -E "JoyBrush|FATAL" | tail -200 > "$OUT/words-logcat.txt"
grep -ohE 'text="[^"]*(saved|Saved|too big|biggest|leave|Leave)[^"]*"' "$OUT"/ui_*.xml | sort -u
