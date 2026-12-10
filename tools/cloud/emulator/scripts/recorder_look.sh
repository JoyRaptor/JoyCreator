# W1-P042: the screen recorder's burned-in visualiser draws a VisLab look. Two short screen recordings on the
# emulator, started straight through TransparentPermissionActivity (startHere; the screen-capture consent is
# pre-allowed with appops on this throwaway emulator), no sound:
#   1. style "vislab:northern-lights"  -> the recording's bottom strip (18%) must differ from the screen there
#   2. style "vislab:no-such-look"     -> the planted fault: nothing to draw, so the strip must match the screen
# The check is the strip difference of 1 well above 2 (proof the comparison can fail), plus the arm line in the log.
# Prints RESULT lines and "RECORDER_LOOK: n passed, m failed" (exit 1 when any failed).
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
through_intro
adb shell appops set "$PKG" PROJECT_MEDIA allow
command -v ffmpeg >/dev/null || { echo "no ffmpeg on the runner"; }

# set_style <style id>: write the recorder's visualiser prefs (app stopped), armed, with this style
set_style() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" > /tmp/prefs.xml 2>/dev/null
    python3 - /tmp/prefs.xml /tmp/prefs2.xml "$1" <<'PY'
import re, sys
src, dst, style = sys.argv[1], sys.argv[2], sys.argv[3]
try:
    x = open(src, encoding="utf-8").read()
except Exception:
    x = ""
if "<map" not in x:
    x = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
x = re.sub(r'\s*<boolean name="fadrec_live_viz" value="[^"]*" />', "", x)
x = re.sub(r'\s*<string name="fadrec_live_viz_style">[^<]*</string>', "", x)
x = x.replace("</map>", '    <boolean name="fadrec_live_viz" value="true" />\n'
                        '    <string name="fadrec_live_viz_style">%s</string>\n</map>' % style)
open(dst, "w", encoding="utf-8").write(x)
PY
    adb push /tmp/prefs2.xml /data/local/tmp/rl_prefs.xml >/dev/null
    adb shell "run-as $PKG cp /data/local/tmp/rl_prefs.xml shared_prefs/app_prefs.xml"
    adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" | grep -E "fadrec_live_viz" | tr -d '\r'
}

# record <name>: about 10 s of screen recording, then the newest mp4 copied to $OUT/<name>.mp4
record() {
    local name=$1
    adb shell "touch /data/local/tmp/rl_mark_$name"
    launch_app; settle 10
    tap_text "Got it" >/dev/null 2>&1
    adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.fadrec.ui.TransparentPermissionActivity" \
        --ez startHere true --ez com.fadcam.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO true >/dev/null
    settle 6
    shot "${name}_screen_mid_recording"
    adb exec-out screencap -p > "/tmp/${name}_screen.png"
    settle 6
    adb shell am startservice -n "$PKG/com.fadcam.fadrec.services.ScreenRecordingService" \
        -a com.fadcam.ACTION_STOP_SCREEN_RECORDING >/dev/null 2>&1
    settle 8
    adb logcat -d | grep -E "Live visualizer|RecorderLook|VisLab look" | head -20 | tee "$OUT/${name}_log.txt"
    local f
    f=$(adb shell "find /sdcard/ /data/data/$PKG/ /data/media/0/ -name '*.mp4' -newer /data/local/tmp/rl_mark_$name 2>/dev/null" \
        | tr -d '\r' | grep -v '_webcam' | head -1)
    echo "$name recording: ${f:-none}"
    [ -n "$f" ] && adb pull "$f" "$OUT/${name}.mp4" >/dev/null 2>&1
    ls -l "$OUT/${name}.mp4" 2>&1
}

# strip_diff <name>: mean absolute difference (0..255) between the recording's bottom 18% at 4 s and the screenshot's
strip_diff() {
    local name=$1
    [ -s "$OUT/${name}.mp4" ] || { echo 999; return; }
    ffmpeg -loglevel error -y -ss 4 -i "$OUT/${name}.mp4" -frames:v 1 "$OUT/${name}_frame4s.png" </dev/null
    python3 - "$OUT/${name}_frame4s.png" "/tmp/${name}_screen.png" <<'PY'
import subprocess, sys
def gray(path, w=108, h=222):
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", path, "-vf", "scale=%d:%d,format=gray" % (w, h),
                          "-f", "rawvideo", "-"], capture_output=True).stdout
    return raw, w, h
a, w, h = gray(sys.argv[1]); b, _, _ = gray(sys.argv[2])
if len(a) != w * h or len(b) != w * h:
    print(998); sys.exit()
y0 = int(h * 0.82)
s = n = 0
for y in range(y0, h):
    for x in range(w):
        s += abs(a[y * w + x] - b[y * w + x]); n += 1
top = sum(abs(a[y * w + x] - b[y * w + x]) for y in range(int(h * 0.3), int(h * 0.6)) for x in range(w)) / (w * int(h * 0.3))
print("%.1f %.1f" % (s / n, top))
PY
}

set_style "vislab:northern-lights"
record look
set_style "vislab:no-such-look"
record nolook

read -r LOOK_STRIP LOOK_TOP <<< "$(strip_diff look)"
read -r NO_STRIP NO_TOP <<< "$(strip_diff nolook)"
echo "strip difference: look=$LOOK_STRIP (top $LOOK_TOP)  no-such-look=$NO_STRIP (top $NO_TOP)"

grep -q "VisLab look=northern-lights" "$OUT/look_log.txt" \
    && result "the recorder armed the VisLab look" 1 || result "the recorder armed the VisLab look" 0
[ -s "$OUT/look.mp4" ] && result "a recording was made with the look armed" 1 || result "a recording was made with the look armed" 0
grep -q "stopped drawing" "$OUT/look_log.txt" \
    && result "the look never broke on the recording" 0 || result "the look never broke on the recording" 1
python3 -c "import sys; a=float('${LOOK_STRIP:-0}'); b=float('${NO_STRIP:-999}'); sys.exit(0 if a < 900 and b < 900 and a > b + 8 else 1)" \
    && result "the look is drawn on the recording's strip ($LOOK_STRIP vs $NO_STRIP with no look)" 1 \
    || result "the look is drawn on the recording's strip ($LOOK_STRIP vs $NO_STRIP with no look)" 0

adb shell appops set "$PKG" PROJECT_MEDIA default
adb logcat -d -t 600 | grep -E "FATAL|AndroidRuntime" | head -20
echo "RECORDER_LOOK: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
