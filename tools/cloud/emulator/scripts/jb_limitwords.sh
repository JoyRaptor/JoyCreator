# The words a person reads near and over the biggest a drawing file can be (BIG-2), on screen, with the bounds brought
# within reach of a one-stroke drawing (bench steps "limits" and "openroom").
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
room() {  # parts nearly
    adb shell am force-stop "$PKG" >/dev/null 2>&1
    adb shell "am start -n $PKG/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench band0 --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 --es jb_bench_then 'wait 3000;limits $1 $2;openroom'" >/dev/null
    sleep 25
}
# The software GPU draws the ink brush blank, so the walk paints with Soft air.
soft_air() { tap_text "tap again for the brushes"; settle 4; tap_text "Soft air"; settle 3; dump brushes_$1; key KEYCODE_BACK; settle 3; }
banner_shots() { local i; settle 10; for i in 1 2 3 4 5 6 7 8; do settle 1; shot "$1_$i"; dump "$1_$i"; done; }
size=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: //'); W=${size%x*}; H=${size#*x}

room 65534 0
soft_air near
shot room
adb shell input swipe $((W * 3 / 10)) $((H / 2)) $((W * 7 / 10)) $((H * 6 / 10)) 600
banner_shots nearly

adb shell "rm -f /sdcard/Android/data/$PKG/files/joybrush/current.joybrush*"
room 1 0.9
soft_air over
adb shell input swipe $((W * 3 / 10)) $((H * 4 / 10)) $((W * 7 / 10)) $((H / 2)) 600
banner_shots refused
key KEYCODE_BACK
settle 3
shot leaving
dump leaving
adb logcat -d -v time | grep -E "JoyBrush|FATAL" | tail -200 > "$OUT/words-logcat.txt"
grep -ohE 'text="[^"]*(saved|Saved|too big|biggest|leave|Leave)[^"]*"' "$OUT"/ui_*.xml | sort -u
