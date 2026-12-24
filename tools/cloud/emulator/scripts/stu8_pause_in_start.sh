#!/usr/bin/env bash
# STU-8d (owner, 12-03 to 12-13: "pause does not pause"): a pause tap that lands while play is STILL STARTING pauses.
#
# Play waits for the sound lanes (up to 400 ms) before the film rolls. A shell cannot tap inside that wait (two
# `input tap` calls land about a second apart, stu8_pause_holds.sh), so the editor clicks its own play button twice
# (debug builds only: studio_debug_tap_pair_at_ms / _gap_ms), a few ms apart, three launches with gaps 0, 10, 30 ms.
# A film with three sound lanes under it, as in stu8_pause_holds.sh.
#   every launch ends on a standing clock; at least one pause tap is logged "while play was still starting"
# Run 50216194449: 4 of 4, the 10 ms pair landed inside the wait and held, and no start ran after any pause.
# OLD_RULE=1 (studio_debug_old_play_rule: the rule before STU-8) is NOT a working control on the emulator (run
# 50218653359): the sound lanes are ready in 1 to 23 ms there, the old rule started them after the pause, but the
# picture never rolled on, so the clock stood still either way. The fault itself rests on run-playintent.sh (the old
# rule as control) and a finger on a phone.
# Prints RESULT lines and "STU8_PAUSE_IN_START: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_PAUSE_IN_START: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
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
OLD_RULE=${OLD_RULE:-0}
EXTRA_OLD=""; [ "$OLD_RULE" = 1 ] && EXTRA_OLD="--ez studio_debug_old_play_rule true"
echo "rule: $([ "$OLD_RULE" = 1 ] && echo "the one before STU-8 (control)" || echo "today's")"
RAN_ON=0; IN_START=0; PAIRS=0
for GAP in 0 10 30; do
    adb shell am force-stop "$PKG"; settle 2
    adb logcat -c
    adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_PH" \
        --el studio_debug_tap_pair_at_ms 15000 --el studio_debug_tap_pair_gap_ms "$GAP" $EXTRA_OLD >/dev/null
    settle 10
    fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; fi
    settle 9            # the pair is clicked 15 s after the editor opened
    R=$(still 4); S=$?
    P=$(adb logcat -d | grep -c "Debug tap pair")
    H=$(adb logcat -d | grep -c "Pause tap while play was still starting")
    A=$(adb logcat -d | grep -c "Play refused")
    PAIRS=$((PAIRS+P)); IN_START=$((IN_START+H))
    echo "gap $GAP ms: clicked pairs $P, the clock read $R, pause taps while still starting $H, starts refused $A"
    adb logcat -d | grep -E "Debug tap pair|armForPlay: started|Pause tap while play|Play refused" | tail -6
    if [ "$S" != 0 ]; then RAN_ON=$((RAN_ON+1)); shot "pis_ran_on_gap_$GAP"; else shot "pis_held_gap_$GAP"; fi
done
result "the editor clicked its play button twice on every launch ($PAIRS of 3)" "$([ "$PAIRS" -ge 3 ] && echo 1 || echo 0)"
result "a pause tapped while play is still starting holds: the film stands still every time (it ran on $RAN_ON of 3)" "$([ "$RAN_ON" = 0 ] && echo 1 || echo 0)"
if [ "$OLD_RULE" != 1 ]; then
    result "the pause landed inside play's starting wait at least once (by the editor's own log: $IN_START)" "$([ "$IN_START" -ge 1 ] && echo 1 || echo 0)"
fi
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
