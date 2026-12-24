# Quick sketch from the lock screen (W1-P032) on a phone locked with a PIN: Android's "new note" request opens a small board
# over the lock screen, a pen stroke draws, Back and the screen turning off end it and keep the drawing, the phone stays
# locked, and nothing but the drawing can be reached.
ALIAS="$PKG/cc.joycreator.joybrush.android.quicksketch.QuickSketchNote"
DIR="/sdcard/Android/data/$PKG/files/joybrush"
W=1080; H=2220; FAILED=0
ok() { if [ "$1" = 0 ]; then echo "PASS $2"; else echo "FAIL $2"; FAILED=$((FAILED + 1)); fi; }
note() { adb shell am start -a android.intent.action.CREATE_NOTE -n "$ALIAS" 2>&1; }
locked() { adb shell dumpsys trust | grep -m1 -o "deviceLocked=[01]" | grep -q 1; }
keyguard() { adb shell dumpsys activity activities | grep -q "KeyguardShowing=true"; }
top() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
# Drawings with ink in them (an empty one is under 1 KB); two sketches of one minute share a name, so names do not count.
sketches() { adb shell "find $DIR -maxdepth 1 -name 'drawing-*.joybrush' -size +4000c 2>/dev/null | wc -l" | tr -d '\r '; }
lock() { adb shell input keyevent 223; sleep 3; adb shell input keyevent 224; sleep 2; }
bench() { adb logcat -c; adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench "$1" >/dev/null; sleep 8; adb logcat -d -s JoyBrushPerf:I | grep "quickSketch switch"; adb shell input keyevent 3; sleep 2; }
draw() { adb shell input stylus swipe $((W / 4)) $((H * 4 / 10)) $((W * 3 / 4)) $((H / 2)) 700; sleep 2; }
# ink <before.png> <after.png>: how many pixels differ in the middle of the page
ink() { python3 - "$1" "$2" <<'PY'
import sys
from PIL import Image, ImageChops
a, b = (Image.open(p).convert("L") for p in sys.argv[1:3])
w, h = a.size
box = (w // 5, h * 35 // 100, w * 4 // 5, h * 55 // 100)
print(sum(1 for v in ImageChops.difference(a.crop(box), b.crop(box)).getdata() if v > 60))
PY
}
python3 -c "import PIL" 2>/dev/null || pip3 install -q pillow
last() { ls -t "$OUT"/*_"$1".png | head -1; }

note | tee "$OUT/off_before.txt"; sleep 3
grep -qi "error\|does not exist\|exception" "$OUT/off_before.txt"; ok $? "switched off (as shipped), the request finds nothing"
bench quickSketchOn
adb shell cmd package resolve-activity --brief -a android.intent.action.CREATE_NOTE "$PKG" | tee "$OUT/resolve.txt"
adb shell wm dismiss-keyguard; sleep 2
note; sleep 12; shot unlocked_sketch
tap_text "Joybot"; sleep 3; dump unlocked; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/unlocked_list.txt"
grep -qi "Files:" "$OUT/unlocked_list.txt" && grep -qi "Ask Joybot" "$OUT/unlocked_list.txt"; ok $? "on an unlocked phone it is the whole editor"
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 5; adb shell input keyevent 3; sleep 2
adb shell am force-stop "$PKG"   # the first tap of the day finds the app not running: the slowest start there is
adb shell locksettings set-pin 1234
lock; shot locked
locked; ok $? "the phone is locked with a PIN"

BEFORE=$(sketches); adb logcat -c
note; sleep 14; shot sketch_open; dump sketch_open
top; top | grep -q JoyBrushActivity; ok $? "the board opens over the lock screen"
keyguard && locked; ok $? "the phone is still locked under it"
draw; shot sketch_drawn
N=$(ink "$(last sketch_open)" "$(last sketch_drawn)"); echo "pixels changed by the stroke: $N"
[ "${N:-0}" -gt 300 ]; ok $? "a pen stroke draws"

tap_text "Joybot"; sleep 3; shot joybot; dump joybot; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 > "$OUT/joybot_list.txt"
grep -qi "Files:" "$OUT/joybot_list.txt"; [ $? != 0 ]; ok $? "no Files group in the menu"
! grep -qi "Ask Joybot" "$OUT/joybot_list.txt"; ok $? "no way into Joybot's chat"
adb shell input keyevent 4; sleep 3; shot after_back_1
top | grep -q JoyBrushActivity && { adb shell input keyevent 4; sleep 5; }
shot after_back_2
top; ! top | grep -q "JoyBrushActivity\|MainActivity"; ok $? "Back leaves the sketch"
keyguard && locked; ok $? "and the lock screen is there, still locked"
A1=$(sketches); echo "sketches: $BEFORE, now $A1"
[ "$A1" = $((BEFORE + 1)) ]; ok $? "Back kept the drawing"

sleep 61   # the name holds the minute
note; sleep 9; draw; shot second_drawn
adb shell input keyevent 223; sleep 5; adb shell input keyevent 224; sleep 3; shot after_screen_off
top; ! top | grep -q JoyBrushActivity; ok $? "the screen turning off ends the sketch"
keyguard && locked; ok $? "still locked after it"
A2=$(sketches); echo "sketches: now $A2"
[ "$A2" = $((A1 + 1)) ]; ok $? "the screen turning off kept the drawing"

sleep 61
note; sleep 9; draw
dump home_look; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
tap_text "Home" || tap_text "Library"; sleep 5; shot after_home
top; ! top | grep -q "MainActivity\|Library"; ok $? "Home does not open the app behind the lock"
keyguard && locked; ok $? "still locked after Home"
adb shell "cat $DIR/*.json" > "$OUT/index.json"; adb shell ls -la "$DIR" > "$OUT/files.txt"
adb logcat -d > "$OUT/logcat_all.txt"
! grep -q "FATAL EXCEPTION" "$OUT/logcat_all.txt"; ok $? "no crash"

adb shell locksettings clear --old 1234
bench quickSketchOff
note > "$OUT/off_after.txt"; sleep 2; grep -qi "error\|does not exist\|exception" "$OUT/off_after.txt"; ok $? "switched off again, the request finds nothing"
echo "lock sketch TOTAL failed=$FAILED"
[ "$FAILED" = 0 ]
