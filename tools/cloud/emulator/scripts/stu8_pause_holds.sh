#!/usr/bin/env bash
# STU-8 B-1 step 1 (owner, 12-03 to 12-13: "pause does not pause"): a pause must hold.
#
# A film with three sound lanes under it (eight ran this emulator's 16 MB app memory out while the project opened,
# run 49584957992). What this check CAN show on an emulator:
#   play, wait, pause                  -> the clock stands still afterwards
#   play and pause, one after the other -> the clock stands still afterwards (three rounds)
# What it cannot: the bug itself. Play waits for the sound lanes to be ready (2 to 310 ms here), and a second tap
# inside that wait was read as another "play". Two taps from one shell command arrive about a second apart on the
# emulator, too late; started side by side they sometimes merge into ONE tap, and then the film rightly plays on,
# on the app with the fix and on the app without it alike (runs 49580485355, 49582825441: a single start in the
# log, no second tap). So that case rests on the rule test (run-playintent.sh, the old rule as control) and needs
# a finger on a phone. The editor logs "Pause tap while play was still starting" when it happens; counted here.
# Prints RESULT lines and "STU8_PAUSE_HOLDS: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_PAUSE_HOLDS: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
# a screen dump that cannot hand back the PREVIOUS screen
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
n_of() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | head -1; }
clock() {   # the transport clock's text (the first mm:ss on screen), from a fresh dump
    fresh_dump || { settle 1; fresh_dump; }
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '[0-9]{2}:[0-9]{2}(\.[0-9]+)?' | head -1
}
# still <seconds>: two readings of the clock that far apart; prints "a b", returns 0 when they are the same
still() { local a b; a=$(clock); settle "${1:-4}"; b=$(clock); echo "$a $b"; [ -n "$a" ] && [ "$a" = "$b" ]; }

PID_PH=emu-pause-holds-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_PH

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the film and the sound)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=720x1280:rate=30:duration=60 -c:v libx264 -g 30 -pix_fmt yuv420p /tmp/ph_main.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i sine=frequency=330:duration=60 -ar 22050 -ac 1 /tmp/ph_a.wav \
  || { result "make the film and the sound" 0; finish; }
adb push /tmp/ph_main.mp4 /data/local/tmp/ph_main.mp4 >/dev/null
adb push /tmp/ph_a.wav /data/local/tmp/ph_a.wav >/dev/null
adb shell chmod 644 /data/local/tmp/ph_main.mp4 /data/local/tmp/ph_a.wav

python3 - /tmp/ph_project.json <<'PY'
import json, sys
film = {"id": "ph-main-0000-4000-8000-000000000001", "name": "Film", "sourceUri": "project://main.mp4", "inPointMs": 0,
        "outPointMs": 60000, "sourceDurationMs": 60000, "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0,
        "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
audio = [{"id": "ph-a%d" % i, "sourceUri": "project://a.wav", "sourceDurationMs": 60000, "inPointMs": 0,
          "outPointMs": 60000, "offsetMs": 0, "volumeLevel": 0.2, "label": "Sound %d" % i} for i in range(3)]
d = {"schemaVersion": 7, "id": "emu-pause-holds-0001", "name": "Pause holds", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [film], "overlayClips": [], "rippleMode": "ripple", "audioClips": audio, "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/ph_project.json /data/local/tmp/ph_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/ph_project.json $P/project.json && run-as $PKG cp /data/local/tmp/ph_main.mp4 $P/main.mp4 && run-as $PKG cp /data/local/tmp/ph_a.wav $P/a.wav"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_PH" >/dev/null
settle 14
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi
shot ph_opened

fresh_dump
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
[ -n "$PLAY" ] || { shot ph_no_play_button; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; result "the play button is found" 0; finish; }
set -- $PLAY; PX=$1; PY=$2
echo "play button at $PX,$PY"

# ── play, wait, pause: the plain case, and it readies the sound lanes for the rounds below ───────────────────────
C0=$(clock)
tap "$PX" "$PY"; settle 5
tap "$PX" "$PY"; settle 2
R=$(still 4); S=$?
set -- $R; C1=${1:-}; C2=${2:-}
shot ph_plain_pause
result "the film played (the clock moved on from $C0 to $C1)" "$([ -n "$C1" ] && [ "$C1" != "$C0" ] && echo 1 || echo 0)"
result "play, wait, pause: the clock stands still afterwards ($C1 then $C2)" "$([ "$S" = 0 ] && echo 1 || echo 0)"
if [ "$S" != 0 ]; then tap "$PX" "$PY"; settle 2; fi   # it ran on: stop it, so the rounds start from a paused film

# ── play and pause, one right after the other, three rounds ──────────────────────────────────────────────────────
RAN_ON=0
for ROUND in 1 2 3; do
    adb shell "input tap $PX $PY; input tap $PX $PY"
    settle 3
    R=$(still 4); S=$?
    echo "round $ROUND: the clock read $R"
    if [ "$S" != 0 ]; then
        RAN_ON=$((RAN_ON+1)); shot "ph_ran_on_round_$ROUND"
        tap "$PX" "$PY"; settle 2      # stop it for the next round
    fi
done
shot ph_after_rounds
HITS=$(adb logcat -d | grep -c "Pause tap while play was still starting")
echo "second taps that arrived while play was still starting, by the editor's own log: $HITS (0 on an app from before 12-15, which has no such line)"
result "play and pause one right after the other, three times: the film stands still every time (it ran on $RAN_ON times)" "$([ "$RAN_ON" = 0 ] && echo 1 || echo 0)"

adb logcat -d | grep -E "armForPlay: started|Pause tap while play" | tail -8
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
