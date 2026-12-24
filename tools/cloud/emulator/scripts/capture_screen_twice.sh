# Capture, Screen: Record tapped twice as fast as a hand can, eight times over; Android's question must open once each time.
# (capture_edges tries it once, which passes or fails by luck.) Android's prompt is left with Back; nothing is recorded. Emulator only.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"; res() { echo "$1" | tee -a "$R"; }
place() { dump place >/dev/null 2>&1; python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    if sys.argv[1] in (n.get('content-desc') or '') + '|' + (n.get('text') or ''):
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds'))); print((a + c) // 2, (b + d) // 2); break
PY
}
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room capture >/dev/null 2>&1; settle 8
tap_text "Record the screen" >/dev/null 2>&1; settle 3; shot screen_mode
AT=$(place "Start recording"); [ -n "$AT" ] || { res "FAIL setup: no Start recording in view"; exit 1; }
twice=0; none=0
for i in 1 2 3 4 5 6 7 8; do
    adb logcat -c; adb shell "input tap $AT & input tap $AT; wait"; settle 4
    Q=$(adb logcat -d -s ActivityTaskManager:I 2>/dev/null | grep -c "START.*MediaProjectionPermissionActivity"); echo "round $i: asked $Q times"
    [ "$Q" -gt 1 ] && twice=$((twice + 1)); [ "$Q" = 0 ] && none=$((none + 1))
    for _ in 1 2 3; do adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$PKG" && break; key KEYCODE_BACK; settle 2; done
done
shot after
[ "$twice" = 0 ] && res "PASS asked once, eight times over" || res "FAIL asked more than once in $twice of 8 rounds"
[ "$none" = 0 ] && res "PASS and asked every time" || res "FAIL not asked at all in $none of 8 rounds"
[ "$twice" = 0 ] && [ "$none" = 0 ]
