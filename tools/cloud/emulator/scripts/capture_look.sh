# Capture's three pages on its graffiti wall (owner, 2027-01-02: "spectacular ... let's do 1"): each ready, recording and
# paused, upright and on its side, the picture filling the screen and hidden, a small phone with the biggest text.
. "$HERE_LIB/lib_app.sh"
dump() {
    local i
    for i in 1 2 3 4; do
        adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml" >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml && return 0
        sleep 1
    done
    : > /tmp/ui.xml
}
trap 'adb shell settings put system accelerometer_rotation 1; adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
OUT="${OUT:-$PWD/emu-out}"
see() { for _ in 1 2 3 4 5 6; do dump; grep -q "$1" /tmp/ui.xml && return 0; sleep 2; done; return 1; }
# there <words>: press it, or say that it is not there
there() { see "$1" && tap_text "=$1" >/dev/null 2>&1 || tap_text "$1" >/dev/null 2>&1 || { echo "FAIL not there: $1"; shot "missing_$(echo "$1" | tr ' ' '_')"; return 1; }; }
turn() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 8; }
CAM="$(sed -n 's/.*name="capture_ui_mode_camera_hint">\([^<]*\)<.*/\1/p' app/src/main/res/values/strings_capture.xml)"
SCR="$(sed -n 's/.*name="capture_ui_mode_screen_hint">\([^<]*\)<.*/\1/p' app/src/main/res/values/strings_capture.xml)"
AUD="$(sed -n 's/.*name="capture_ui_mode_audio_hint">\([^<]*\)<.*/\1/p' app/src/main/res/values/strings_capture.xml)"
through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
# the animations on: the wall's light and the reels are part of the look
adb shell settings put global animator_duration_scale 1
P=$(dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Capture: Record" 0 | head -1); [ -n "$P" ] && adb shell input tap $P; settle 9
see "Advanced voice" && { P=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Advanced voice" 0 | head -1); adb shell input tap $P; settle 9; }
shot audio_ready
there "Record"; settle 9; shot audio_recording
there "Bookmark"; settle 2; there "Pause"; settle 3; shot audio_paused
turn 1; shot audio_sideways_paused; turn 0
there "Stop and save"; settle 5; shot audio_saved; there "Record more"; settle 4; shot audio_more; there "Stop and save"; settle 3
adb shell input keyevent 4; settle 4; shot after_back
see "$SCR" || { P=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Capture: Record" 0 | head -1); [ -n "$P" ] && adb shell input tap $P; settle 9; }
there "$SCR"; settle 5; shot screen_ready
there "Start recording"; settle 4; tap_text "=Start now" >/dev/null 2>&1; settle 7; shot screen_recording
there "Pause"; settle 3; shot screen_paused; there "Stop recording"; settle 8
turn 1; shot screen_sideways; turn 0
there "$CAM"; settle 9; shot camera_ready
there "Start recording"; settle 8; shot camera_recording
there "Pause"; settle 3; shot camera_paused; turn 1; shot camera_sideways_paused; turn 0
there "Resume"; settle 3; there "Stop recording"; settle 9; shot camera_after
turn 1; settle 3; shot camera_sideways
there "Hide the picture"; settle 3; shot camera_sideways_hidden; turn 0; shot camera_hidden; there "Show the picture"; settle 5
there "Recording settings"; settle 4; shot camera_settings; adb shell input keyevent 4; settle 4
# a small phone with the biggest text
adb shell wm size 720x1280; adb shell wm density 320; adb shell settings put system font_scale 1.6; settle 10
shot small_camera; there "$SCR"; settle 4; shot small_screen; there "$AUD"; settle 4; shot small_audio
echo "done: $(where 2>/dev/null)"
