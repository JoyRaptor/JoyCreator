#!/usr/bin/env bash
# STU-8d, the engine switch (owner, 12-03 to 12-13: "pause does not pause", "it plays on after I pause").
#
# A project whose film has a ping-pong loop opens on the old single-clip player: the loop's backward leg needs a
# reversed copy of the film, baked in the background. When the bake lands while the film plays, the editor switches
# to the gapless engine. Before 12-15 the old player was left playing under the engine, with its sound, and the
# engine sat paused at the film's start: pause then reached only the engine, and the film's sound played on.
#
# Staged here: the film (with a steady tone as its own sound) is played at once, before the bake lands; the check
# waits for the switch, lets it play, then presses pause. Judged from Android's own list of the app's sound players
# (dumpsys audio, "state:started" against "paused"), the transport clock and the editor's log.
# Prints RESULT lines and "STU8_ENGINE_SWITCH: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_ENGINE_SWITCH: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
n_of() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | head -1; }
clock() {
    fresh_dump || { settle 1; fresh_dump; }
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '[0-9]{2}:[0-9]{2}(\.[0-9]+)?' | head -1
}
secs() { echo "$1" | awk -F'[:.]' 'NF>=2 { print $1*60+$2; exit } { print -1 }'; }
# the app's sound players and their states, from Android's own list
players() { adb shell dumpsys audio | grep "AudioPlaybackConfiguration" | grep "u/pid:$APP_UID/"; }
started() { players | grep -c "state:started"; }

PID_ES=emu-engine-switch-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_ES

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the film)" 0; finish; fi
# 25 s, 1280x720, every frame different, with a 440 Hz tone as its own sound: long enough that the reverse bake
# lands while it plays forward.
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=1280x720:rate=30:duration=25 -f lavfi -i sine=frequency=440:duration=25 \
    -c:v libx264 -preset veryfast -g 30 -pix_fmt yuv420p -c:a aac -b:a 96k -shortest /tmp/es_main.mp4 \
  || { result "make the film" 0; finish; }
adb push /tmp/es_main.mp4 /data/local/tmp/es_main.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/es_main.mp4

python3 - /tmp/es_project.json <<'PY'
import json, sys
film = {"id": "es-main-0000-4000-8000-000000000001", "name": "Film", "sourceUri": "project://main.mp4", "inPointMs": 0,
        "outPointMs": 25000, "sourceDurationMs": 25000, "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0,
        "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0,
        "loopMode": 2, "loopBeforeMs": 0, "loopAfterMs": 25000}
d = {"schemaVersion": 7, "id": "emu-engine-switch-0001", "name": "Engine switch", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [film], "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/es_project.json /data/local/tmp/es_project.json >/dev/null

through_intro
APP_UID=$(adb shell dumpsys package "$PKG" | grep -m1 -o "userId=[0-9]*" | cut -d= -f2)
echo "app uid: $APP_UID"
[ -n "$APP_UID" ] || { result "the app's user id is found (for its sound players)" 0; finish; }
adb shell am force-stop "$PKG"; settle 2
# A bake from an earlier run would make the project open straight on the engine: none on a fresh emulator, but say so.
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/es_project.json $P/project.json && run-as $PKG cp /data/local/tmp/es_main.mp4 $P/main.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_ES" >/dev/null

# Play as soon as the play button is there: the bake started when the project opened.
PX=""; PY=""
for i in $(seq 1 30); do
    if fresh_dump; then
        if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 1; continue; fi
        PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
        if [ -n "$PLAY" ]; then set -- $PLAY; PX=$1; PY=$2; break; fi
    fi
    settle 1
done
[ -n "$PX" ] || { shot es_no_play_button; result "the play button is found" 0; finish; }
settle 2   # the old player prepares
tap "$PX" "$PY"
T_PLAY=$(date +%s)
shot es_playing
settle 3
BEFORE_SWITCH=$(adb logcat -d | grep -c "rebuilding gapless playlist for TRUE ping-pong")
C_OLD=$(clock)
echo "3 s after play: the clock reads $C_OLD; switches already logged: $BEFORE_SWITCH; app sound players:"; players | sed 's/attr:.*//'

# Wait for the bake to land and the engine to take over (up to 60 s).
SWITCHED=0
for i in $(seq 1 60); do
    if adb logcat -d | grep -q "rebuilding gapless playlist for TRUE ping-pong"; then SWITCHED=1; break; fi
    settle 1
done
T_SWITCH=$(( $(date +%s) - T_PLAY ))
adb logcat -d | grep -E "Reverse bake|rebuilding gapless|Engine switch|no longer gapless" | tail -6
if [ "$SWITCHED" != 1 ]; then shot es_no_switch; result "the reverse bake landed and the editor switched to the engine (waited 60 s)" 0; finish; fi
if [ "$BEFORE_SWITCH" != 0 ]; then
    result "the switch came while the film played (it came within 3 s of play, before the film was seen playing)" 0; finish
fi
echo "the switch came $T_SWITCH s after play"
settle 3
C_AFTER=$(clock)
N_PLAYING=$(started)
echo "3 s after the switch: the clock reads $C_AFTER; app sound players started: $N_PLAYING"; players | sed 's/attr:.*//'
shot es_after_switch
result "after the switch the film plays on (the clock moved on from $C_OLD to $C_AFTER)" \
    "$([ "$(secs "$C_AFTER")" -gt "$(secs "$C_OLD")" ] && echo 1 || echo 0)"
result "after the switch ONE sound player plays the film (started: $N_PLAYING; two = the old player left playing under the engine)" \
    "$([ "$N_PLAYING" = 1 ] && echo 1 || echo 0)"

tap "$PX" "$PY"
settle 3
N_AFTER_PAUSE=$(started)
C_P1=$(clock); settle 3; C_P2=$(clock)
echo "after pause: app sound players started: $N_AFTER_PAUSE; the clock read $C_P1 then $C_P2"; players | sed 's/attr:.*//'
shot es_paused
result "pause stops every sound player of the app (started after pause: $N_AFTER_PAUSE)" "$([ "$N_AFTER_PAUSE" = 0 ] && echo 1 || echo 0)"
result "pause holds the clock ($C_P1 then $C_P2)" "$([ -n "$C_P1" ] && [ "$C_P1" = "$C_P2" ] && echo 1 || echo 0)"

adb logcat -d | grep -E "Engine switch:" | tail -2
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
