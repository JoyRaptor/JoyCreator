# P090: the capture gadgets (compass, sound meter, level, metal finder). Capture's side menu rows that said "Soon" are
# now toggles; turned on, the gadgets are drawn on the camera picture (the emulator's EMULATED camera; emulator.yml turns
# the camera on for scripts named capture_*). The emulator's sensors are fake and set from the console, so the level is
# tilted on purpose. The mic is silent (-noaudio).
# Checks (RESULT lines, "CAPTURE_GADGETS: n passed, m failed"):
#   1. the four rows show and read Off, then On after a tap; the choice is remembered in capture_gadgets.xml
#   2. the camera picture gains gadget pixels (cyan-ish, the index/bubble/bar) with the gadgets on, against the same
#      screen with them off (the control: off must count clearly fewer, so the count can fail)
#   3. a short recording, if the emulator can encode: its frame's top band differs from a gadgets-off recording
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }

open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null; settle 10; }
dismiss() { for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done; }

# cyan <png> : how many pixels of the screen's upper 60% look like the gadgets' cyan (s_armed) or go-green glow
cyan() {
    python3 - "$1" <<'PY'
import subprocess, sys
w, h = 216, 444
raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", sys.argv[1], "-vf", "scale=%d:%d" % (w, h),
                      "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True).stdout
if len(raw) != w * h * 3:
    print(-1); sys.exit()
n = 0
for y in range(0, int(h * 0.6)):
    for x in range(w):
        i = (y * w + x) * 3
        r, g, b = raw[i], raw[i + 1], raw[i + 2]
        if g > 150 and b > 150 and r < 120:
            n += 1
print(n)
PY
}

prefs_dump() { adb shell "run-as $PKG cat shared_prefs/capture_gadgets.xml" 2>/dev/null | tr -d '\r'; }

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
# The preview sleeps until held awake ("Hold to wake up the camera").
wake() { hold_text "Hold to wake" 1200 >/dev/null 2>&1; settle 4; }
through_intro
settle 3
open_capture; dismiss; wake
shot gadgets_off_capture
adb exec-out screencap -p > /tmp/off1.png
settle 3
adb exec-out screencap -p > /tmp/off2.png

echo "######## side menu"
tap_text "btnHamburgerMenu" || echo "NO hamburger"
settle 3
shot sidebar_open
for want in "Compass" "Sound meter" "Level" "Metal finder"; do
    found=0
    for s in 1 2 3 4 5 6; do
        dump
        if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=$want" | grep -qv '^0$'; then found=1; break; fi
        swipe 540 1800 540 900 400; settle 1
    done
    [ "$found" = 1 ] && result "side menu shows the $want row" 1 || result "side menu shows the $want row" 0
    if [ "$found" = 1 ]; then
        shot "row_${want// /_}_before"
        tap_text "=$want"; settle 2
    fi
done
shot sidebar_gadgets_on
dump sidebar_gadgets_on
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "compass|sound|level|metal|On$|Off$" | head -30
P=$(prefs_dump); echo "$P"
for g in compass sound_meter clinometer metal_detector; do
    echo "$P" | grep -q "name=\"on_$g\" value=\"true\"" && result "$g remembered on" 1 || result "$g remembered on" 0
done
# The level is tilted 8 degrees and the field raised, so the drawing has something to show.
adb emu sensor set acceleration 1.36:9.66:0.3 >/dev/null 2>&1
adb emu sensor set magnetic-field 30:-90:-40 >/dev/null 2>&1
key 4; settle 2
open_capture; dismiss; wake
settle 2
shot gadgets_on_capture
adb exec-out screencap -p > /tmp/on1.png
settle 3
shot gadgets_on_capture_3s
adb exec-out screencap -p > /tmp/on2.png
adb emu sensor set acceleration 0:9.81:0 >/dev/null 2>&1
settle 3
shot gadgets_on_level
OFF1=$(cyan /tmp/off1.png); OFF2=$(cyan /tmp/off2.png); ON1=$(cyan /tmp/on1.png); ON2=$(cyan /tmp/on2.png)
echo "cyan pixels: off $OFF1 $OFF2   on $ON1 $ON2"
python3 -c "import sys; o=max($OFF1,$OFF2); n=min($ON1,$ON2); sys.exit(0 if o >= 0 and n > o + 40 else 1)" \
    && result "gadgets drawn on the camera picture (cyan px off $OFF1/$OFF2, on $ON1/$ON2)" 1 \
    || result "gadgets drawn on the camera picture (cyan px off $OFF1/$OFF2, on $ON1/$ON2)" 0
adb logcat -d | grep -E "CaptureGadgets|GadgetLayerGl" | head -20 | tee "$OUT/gadgets_log.txt"
grep -q "failed" "$OUT/gadgets_log.txt" && result "no gadget draw failures in the log" 0 \
    || result "no gadget draw failures in the log" 1

echo "######## recording (best effort: the emulator may not encode)"
videos() { adb shell "find /sdcard/ /data/data/$PKG/ -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort; }
record_one() {
    videos > /tmp/before.txt
    tap_text "buttonStartStop" >/dev/null || echo "NO start button"
    settle 8
    tap_text "buttonStartStop" >/dev/null || echo "NO stop button"
    settle 10
    videos > /tmp/after.txt
    comm -13 /tmp/before.txt /tmp/after.txt | head -1
}
F_ON=$(record_one)
echo "recording with gadgets: ${F_ON:-none}"
if [ -n "$F_ON" ]; then
    adb pull "$F_ON" "$OUT/gadgets_on.mp4" >/dev/null
    ffmpeg -loglevel error -y -ss 4 -i "$OUT/gadgets_on.mp4" -frames:v 1 "$OUT/gadgets_on_frame4s.png" </dev/null
    RON=$(cyan "$OUT/gadgets_on_frame4s.png"); echo "recording frame cyan px with gadgets: $RON"
    # control: same recording with all gadgets off
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG rm shared_prefs/capture_gadgets.xml"
    open_capture; dismiss
    F_OFF=$(record_one)
    if [ -n "$F_OFF" ]; then
        adb pull "$F_OFF" "$OUT/gadgets_off.mp4" >/dev/null
        ffmpeg -loglevel error -y -ss 4 -i "$OUT/gadgets_off.mp4" -frames:v 1 "$OUT/gadgets_off_frame4s.png" </dev/null
        ROFF=$(cyan "$OUT/gadgets_off_frame4s.png"); echo "recording frame cyan px without gadgets: $ROFF"
        python3 -c "import sys; sys.exit(0 if $RON > $ROFF + 40 else 1)" \
            && result "gadgets burned into the recording ($RON vs $ROFF)" 1 \
            || result "gadgets burned into the recording ($RON vs $ROFF)" 0
    else
        echo "NOTE no control recording; burn-in not judged"
    fi
else
    echo "NOTE the emulator made no recording; burn-in not judged"
fi

adb logcat -d -t 800 | grep -E "FATAL|AndroidRuntime" | head -20
echo "CAPTURE_GADGETS: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
