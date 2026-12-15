#!/usr/bin/env bash
# STU-8d, the buffering blip (owner, 12-12: "the sound clip skips when the main clip is 1.5x"): A STALL OF THE PICTURE
# HOLDS THE SOUND LANES, on the emulator.
#
# A heavy film (1080p, 60 frames a second, every frame different) at double speed asks the emulator's software decoder
# for 120 frames a second, so the picture's player stops now and then to wait for frames while it still means to play
# (a stall). A steady tone plays on a sound lane under it.
# Before the fix every stall was taken for a pause: every sound lane was paused and parked, its drift calibration
# thrown away, and seeked again when the picture rolled: a skip in the sound each time. The calibration says so in the
# log ("drift baseline"): it is measured again after every stall. Now a stall only pauses the lanes that were sounding
# and they go on from where they stopped: one calibration for the whole film, and the editor's trace says "sound-stall
# hold" and "sound-stall resume in place" (an app from before this fix prints neither).
# If the emulator never stalls there is nothing to judge, and the check says so instead of passing.
# Prints RESULT lines and "STU8_SOUND_STALL: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_SOUND_STALL: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
n_of() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | head -1; }

PID_SS=emu-sound-stall-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_SS

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the film and the tone)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1920x1080:rate=60:duration=24" -c:v libx264 -preset ultrafast -crf 12 \
    -pix_fmt yuv420p /tmp/ss_film.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=440:sample_rate=44100:duration=24" -c:a aac -b:a 128k /tmp/ss_tone.m4a \
  || { result "make the film and the tone" 0; finish; }
echo "film $(stat -c %s /tmp/ss_film.mp4) bytes, tone $(stat -c %s /tmp/ss_tone.m4a) bytes"
adb push /tmp/ss_film.mp4 /data/local/tmp/ss_film.mp4 >/dev/null
adb push /tmp/ss_tone.m4a /data/local/tmp/ss_tone.m4a >/dev/null
adb shell chmod 644 /data/local/tmp/ss_film.mp4 /data/local/tmp/ss_tone.m4a

# The film clip: 24 s of source at double speed, 12 s on the timeline, its own sound off. The tone: 12 s from 0.
python3 - /tmp/ss_project.json <<'PY'
import json, sys
film = {"id": "ss-clip-0000-4000-8000-000000000001", "name": "film", "sourceUri": "project://film.mp4",
        "inPointMs": 0, "outPointMs": 24000, "sourceDurationMs": 24000, "speedMultiplier": 2.0, "audioMuted": True,
        "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
        "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
tone = {"id": "ss-tone-0000-4000-8000-000000000002", "label": "Tone", "sourceUri": "project://tone.m4a",
        "sourceDurationMs": 24000, "inPointMs": 0, "outPointMs": 12000, "offsetMs": 0, "volumeLevel": 1.0,
        "pan": 0.0, "muted": False}
d = {"schemaVersion": 7, "id": "emu-sound-stall-0001", "name": "Sound stall", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [film], "overlayClips": [], "rippleMode": "ripple", "audioClips": [tone],
                  "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/ss_project.json /data/local/tmp/ss_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/ss_project.json $P/project.json && run-as $PKG cp /data/local/tmp/ss_film.mp4 $P/film.mp4 && run-as $PKG cp /data/local/tmp/ss_tone.m4a $P/tone.m4a"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_SS" --ez stu5a_timing_trace true >/dev/null
settle 14
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi
shot ss_open
fresh_dump
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
[ -n "$PLAY" ] || { shot ss_no_play_button; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; result "the play button is found" 0; finish; }
set -- $PLAY; PX=$1; PY=$2
N_LANES=$(adb logcat -d | grep -c "AudioPlayer\[0\]\|AudioClipPreviewPlayer")
echo "the sound lane's player in the log: $N_LANES lines"

# ── play the whole film once ───────────────────────────────────────────────────────────────────────────────────────
adb logcat -c
tap "$PX" "$PY"
settle 20                                      # the film is 12 s; the decoder may run slower than that
shot ss_after
adb logcat -d > "$OUT/ss_log.txt"
python3 - "$OUT/ss_log.txt" <<'PY' | tee "$OUT/ss_result.txt"
import re, sys
log = open(sys.argv[1], errors="replace").read().splitlines()
def count(pat): return sum(1 for l in log if re.search(pat, l))
stalls = count(r"Playback state: BUFFERING") + count(r"PreviewTiming.*state BUFFERING")
holds = count(r"sound-stall hold lanes=([1-9])")
holds_any = count(r"sound-stall hold")
inplace = count(r"sound-stall resume in place lanes=([1-9])")
seeks = count(r"sound-sync seek lanes=([1-9])")
baselines = count(r"drift baseline \[0\]")
ticks = count(r"PreviewTiming: tick head=")
heads = [int(m.group(1)) for m in (re.search(r"tick head=(-?\d+)", l) for l in log) if m]
print("STALLS %d" % stalls)
print("HOLDS %d %d" % (holds, holds_any))
print("INPLACE %d" % inplace)
print("SEEKS %d" % seeks)
print("BASELINES %d" % baselines)
print("TICKS %d %d" % (ticks, max(heads) if heads else -1))
PY
v() { grep "^$1 " "$OUT/ss_result.txt" | tail -1 | cut -d' ' -f"${2:-2}"; }
STALLS=$(v STALLS); HOLDS=$(v HOLDS); HOLDS_ANY=$(v HOLDS 3); INPLACE=$(v INPLACE); SEEKS=$(v SEEKS)
BASES=$(v BASELINES); TICKS=$(v TICKS); MAXHEAD=$(v TICKS 3)
echo "the picture stalled about $STALLS times; holds $HOLDS (with sound) of $HOLDS_ANY; in-place restarts $INPLACE; seeks $SEEKS; drift calibrations $BASES; $TICKS ticks up to $MAXHEAD ms"
grep -E "sound-stall|sound-sync|drift baseline|drift desync" "$OUT/ss_log.txt" | head -30 | cut -c1-200

result "the film played (the playhead reached $MAXHEAD ms of 12000)" "$([ "${MAXHEAD:--1}" -ge 9000 ] 2>/dev/null && echo 1 || echo 0)"
result "the sound lane played (its drift was calibrated $BASES times)" "$([ "${BASES:-0}" -ge 1 ] 2>/dev/null && echo 1 || echo 0)"
if [ "${STALLS:-0}" -lt 2 ] 2>/dev/null; then
    echo "the picture did not stall while it played (it waited for frames $STALLS times, the start included): nothing to judge"
    result "the emulator stalled the picture while it played, so the stall can be judged ($STALLS waits, the start included)" 0
else
    result "each stall held the sound where it was, it was not parked ($HOLDS holds with the sound sounding; an app from before this fix logs none)" \
        "$([ "${HOLDS:-0}" -ge 1 ] && echo 1 || echo 0)"
    result "and the sound went on from where it stopped ($INPLACE restarts in place; none before the fix)" \
        "$([ "${INPLACE:-0}" -ge 1 ] && echo 1 || echo 0)"
    result "the sound's drift was calibrated once for the whole film, not again after each stall ($BASES times; once per stall before the fix)" \
        "$([ "${BASES:-0}" = 1 ] && echo 1 || echo 0)"
fi
N_CRASH=$(grep -c "FATAL EXCEPTION" "$OUT/ss_log.txt")
result "no crash on the way" "$([ "$N_CRASH" = 0 ] && echo 1 || echo 0)"
finish
