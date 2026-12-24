# SH2-g: JoyBrush paints the store picture itself, stroke by stroke (PaintingBench, tools/show/plan_painting.py), then is photographed
# as it is, with its brushes open, and with its layers open. The kind of paint is the script's name.
# limit: 2100
. "$HERE_LIB/lib_app.sh"
KIND=${PAINT_KIND:-oil}; LIST=fox_$KIND
# a tablet: lying down, 1920 x 1080 (Play wants its pictures 16 by 9), and a painting of that shape
case "$(adb shell wm size)" in *2560*|*1800*) adb shell wm size 1920x1080; adb shell wm density 200; sleep 6; LIST=foxwide_$KIND ;; esac
adb shell settings put global sysui_demo_allowed 1
dm() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null 2>&1; }
bar() { dm enter; dm clock -e hhmm 1200; dm battery -e level 100 -e plugged false; dm network -e wifi show -e level 4 -e mobile hide; dm notifications -e visible false; }
adb logcat -G 4M; adb logcat -c
D=/sdcard/Android/data/$PKG/files/bench
adb shell mkdir -p $D
gunzip -c "$HERE_LIB/assets/store/$LIST.txt.gz" > /tmp/painting.txt
adb push /tmp/painting.txt $D/painting.txt; adb shell chmod 666 $D/painting.txt
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench painting --el jb_start_ms 6000 --el jb_hold_ms 1200000 >/dev/null
for i in $(seq 1 185); do
    sleep 10
    log="$(adb logcat -d -s JoyBrushPerf:I)"
    [ $((i % 9)) = 0 ] && { echo "$log" | grep -E "painting [0-9]+" | tail -1; shot "going_$i"; }
    echo "$log" | grep -q "painting TOTAL" && break
    [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ] && break
done
adb logcat -d -s JoyBrushPerf:I JoyBrushPerf:W > "$OUT/bench_log.txt"; grep -E "TOTAL|refused" "$OUT/bench_log.txt" | tail -5
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
sleep 8; bar; sleep 2; shot painted; dump painted; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml
for w in "=Brushes" "=Brush" "=Layers" "=Colour"; do tap_text "$w" >/dev/null 2>&1 && { sleep 4; shot "open_${w#=}"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; key 4; sleep 2; }; done

grep -q "painting TOTAL" && break
    [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ] && break
done
adb logcat -d -s JoyBrushPerf:I JoyBrushPerf:W > "$OUT/bench_log.txt"; grep -E "TOTAL|refused" "$OUT/bench_log.txt" | tail -5
adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"
sleep 8; bar; sleep 2; shot painted; dump painted; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml
for w in "=Brushes" "=Brush" "=Layers" "=Colour"; do tap_text "$w" >/dev/null 2>&1 && { sleep 4; shot "open_${w#=}"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; key 4; sleep 2; }; done

# The floating recorder's Fan over the painting: open, recording, then drawing on top. Its windows are not in the screen's list, so it is
# touched by place (1080 x 2220, tab at the right edge); a picture after every touch.
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow; adb shell appops set "$PKG" PROJECT_MEDIA allow
adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService" 2>&1 | tail -1; sleep 8; bar; shot fan_tab
adb shell dumpsys window windows | grep -A6 "Window{.*$PKG" | grep -E "Window\{|frame|mFrame" | head -30 | tee "$OUT/fan_windows.txt"
T=${FAN_TAB:-"1066 1200"}
adb shell input tap $T; sleep 3; shot fan_open
adb shell input tap 832 1200; sleep 12; bar; shot fan_recording                      # Record, in the middle of the ring
adb shell input tap $T; sleep 3; shot fan_open_recording
adb shell input tap 830 1265; sleep 3; shot fan_drawing                               # the pencil's place in a take
python3 - > /tmp/marks.sh <<'PY'
import math
def line(p):
    for i, (x, y) in enumerate(p): print("input motionevent", "DOWN" if i == 0 else "UP" if i == len(p) - 1 else "MOVE", int(x), int(y))
line([(735 + 175 * math.cos(a), 880 + 165 * math.sin(a)) for a in [-2.2 + 6.5 * i / 40 for i in range(41)]])
PY
adb push /tmp/marks.sh /data/local/tmp/marks.sh >/dev/null; adb shell input tap 640 1150; sleep 2; shot fan_yellow
adb shell sh /data/local/tmp/marks.sh; sleep 3; bar; sleep 1; shot fan_marked
adb shell input tap $T; sleep 3; bar; sleep 1; shot fan_marked_open
[ -s "$OUT/painted.png" ] || ls "$OUT"/*painted.png   # the log's early lines may have rolled away; the picture is the result
