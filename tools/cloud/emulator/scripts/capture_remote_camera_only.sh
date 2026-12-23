# Remote's page shows the camera only (12-23). Remote on, a browser signed in, then a screen recording with "watch only"
# chosen (the case that would lose it): the browser must get nothing, and the recording must be on the phone. Then a camera
# take, which the browser must get: proof that this check can see a picture when there is one.
# The screen-capture consent is allowed with appops: fine on this throwaway emulator, never on a real phone.
# Run it on phone33: the Android 10 emulator has no encoder for the screen. On an app from before 12-23 all three screen checks FAIL. Named capture_* so the emulated camera is on.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" PROJECT_MEDIA allow
through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" > /tmp/prefs.xml 2>/dev/null
python3 - <<'PY'
x = open("/tmp/prefs.xml", encoding="utf-8").read()
if "</map>" not in x:
    x = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
open("/tmp/prefs2.xml", "w", encoding="utf-8").write(
    x.replace("</map>", '    <string name="pref_streaming_mode">STREAM_ONLY</string>\n</map>'))
PY
adb push /tmp/prefs2.xml /data/local/tmp/rc_prefs.xml >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/rc_prefs.xml shared_prefs/app_prefs.xml"
adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" | grep -c STREAM_ONLY | sed 's/^/INFO watch only is set: /' | tee -a "$OUT/result.txt"

adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
tap_text "Turn Remote on" >/dev/null 2>&1; settle 10
shot remote_on
dump card_code >/dev/null 2>&1
CODE=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    m = re.fullmatch(r'(\d{3}) (\d{3})', n.get('text', ''))
    if m:
        print(m.group(1) + m.group(2)); break
PY
)
adb forward tcp:18080 tcp:8080 >/dev/null
BASE=http://127.0.0.1:18080; JAR="$OUT/way.jar"; JSON='Content-Type: application/json'
in=$(curl -s -m 20 -o /dev/null -w '%{http_code}' -c "$JAR" -X POST -H "$JSON" -d "{\"password\":\"$CODE\",\"mode\":\"code\"}" "$BASE/auth/login")
[ "$in" = 200 ] && say "PASS the browser signs in" || say "FAIL the browser does not sign in ($in)"
pieces() { curl -s -m 20 -b "$JAR" "$BASE/live.m3u8" | tee "$OUT/list_$1.txt" | grep -c "seg-"; }

# 1. The screen
adb shell "touch /data/local/tmp/rc_mark"
adb shell am start -n "$PKG/com.fadcam.fadrec.ui.TransparentPermissionActivity" \
    --ez startHere true --ez com.fadcam.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO true >/dev/null
most=0
for k in 1 2 3 4 5 6 7 8 9 10 11 12; do   # a still screen gives a piece only every 12 seconds
    settle 3
    adb shell input swipe 500 1500 500 $((600 + k % 2 * 1500)) 300
    n=$(pieces screen); [ "$n" -gt "$most" ] && most=$n
done
shot screen_recording
curl -s -m 20 -b "$JAR" "$BASE/status" > "$OUT/status_screen.json"
grep -qE '"isRecording": ?false' "$OUT/status_screen.json" && say "PASS the page does not say the camera is recording" || say "FAIL the page says it is recording, with nothing to show"
adb shell am startservice -n "$PKG/com.fadcam.fadrec.services.ScreenRecordingService" -a com.fadcam.ACTION_STOP_SCREEN_RECORDING >/dev/null 2>&1
settle 3
n=$(pieces screen); [ "$n" -gt "$most" ] && most=$n     # the last pieces stay on offer after a take
head=$(curl -s -m 20 -o /dev/null -w '%{http_code}' -b "$JAR" "$BASE/init.mp4")
[ "$most" = 0 ] && [ "$head" != 200 ] && say "PASS the browser gets nothing of the screen" || say "FAIL the browser gets the screen ($most pieces listed, its header $head)"
settle 7
f=$(adb shell "find /sdcard/ /data/media/0/ -name '*.mp4' -newer /data/local/tmp/rc_mark 2>/dev/null" | tr -d '\r' | head -1)
size=0; [ -n "$f" ] && size=$(adb shell "stat -c %s '$f'" | tr -d '\r')
[ "${size:-0}" -gt 20000 ] && say "PASS the screen recording is on the phone ($size bytes)" || say "FAIL the screen recording is not on the phone (${f:-no file}, ${size:-0} bytes)"

# 2. The camera, for the browser
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 6
curl -s -m 20 -o /dev/null -b "$JAR" -X POST -H "$JSON" -d '{"want":"start"}' "$BASE/recording/toggle"
n=0; for k in 1 2 3 4 5 6 7 8 9 10; do settle 3; n=$(pieces camera); [ "$n" -gt 0 ] && break; done
shot camera_recording
[ "$n" -gt 0 ] && say "PASS the browser gets the camera ($n pieces listed)" || say "FAIL the browser gets nothing of the camera"
curl -s -m 20 -o /dev/null -b "$JAR" -X POST -H "$JSON" -d '{"want":"stop"}' "$BASE/recording/toggle"; settle 5

adb shell appops set "$PKG" PROJECT_MEDIA default
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$PKG" && say "FAIL a crash (logcat)" || say "PASS no crash"
adb logcat -d | grep -E "ScreenRecording|RemoteStream|FATAL" | tail -60 > "$OUT/logcat.txt"
rm -f "$JAR"
! grep -q "^FAIL" "$OUT/result.txt"
