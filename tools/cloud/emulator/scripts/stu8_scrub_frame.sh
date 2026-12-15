#!/usr/bin/env bash
# STU-8c (owner, 12-13: "preview not exact on scrub; single frames cannot be found"): A SCRUBBING FINGER IS SHOWN
# THE EXACT FRAME, on the emulator.
#
# The film writes its own frame number on every frame (a row of boxes, read back from a picture of the screen), and
# has a keyframe every 30 frames. While a finger dragged the timeline the player only ever jumped to keyframes, so
# every picture taken during a drag showed frame 0, 30, 60...; the exact frame came only after the finger lifted.
#   1. A finger comes down, PAUSES, drags, then RESTS on the timeline (still down): the picture must become the
#      exact frame there, a frame between keyframes, and stay that frame when the finger lifts. Before the fix the
#      pause alone killed the drag: after 0.4 s without moving, no move of that touch scrubbed any more (run
#      49649995144: the film stayed on frame 0), which is what a finger aiming slowly at a frame does.
#   2. A SLOW drag (about half a second of film each second): pictures taken while the finger moves must be
#      frames between keyframes, each later than the one before. Before, a drag showed keyframes only.
# Real touch events: input motionevent for the held finger (each event is its own command here, so about a second
# passes between the touch and its first move), input swipe for the slow drag (quick enough off the mark, 56 px a
# second, to be a drag on the app from before too).
# Prints RESULT lines and "STU8_SCRUB_FRAME: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_SCRUB_FRAME: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
is() { python3 -c "import sys; sys.exit(0 if ($1) else 1)" 2>/dev/null && echo 1 || echo 0; }
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
# frame <label>: the frame number the film shows in that picture of the screen (-1 when it cannot be read)
frame() {
    python3 - "$(last_shot "$1")" <<'PY' 2>/dev/null
import struct, sys, zlib
def load(p):
    d = open(p, "rb").read()
    w, h = struct.unpack(">II", d[16:24]); ct = d[25]
    i = 8; idat = b""
    while i < len(d):
        ln = struct.unpack(">I", d[i:i+4])[0]; t = d[i+4:i+8]
        if t == b"IDAT": idat += d[i+8:i+8+ln]
        i += 12 + ln
    raw = zlib.decompress(idat); bpp = 4 if ct == 6 else 3; st = w * bpp
    out = bytearray(); prev = bytearray(st); p = 0
    for y in range(h):
        f = raw[p]; p += 1; line = bytearray(raw[p:p+st]); p += st
        for x in range(st):
            a = line[x-bpp] if x >= bpp else 0; b = prev[x]; c = prev[x-bpp] if x >= bpp else 0
            if f == 1: line[x] = (line[x] + a) & 255
            elif f == 2: line[x] = (line[x] + b) & 255
            elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += line; prev = line
    return w, h, bpp, out
def frame_no(A):
    w, h, bpp, a = A
    xs = []; ys = []
    for y in range(int(h * 0.05), int(h * 0.72), 2):          # the preview only
        for x in range(0, w, 2):
            i = (y * w + x) * bpp
            if a[i+1] > 170 and a[i] < 100 and a[i+2] < 100: xs.append(x); ys.append(y)
    if len(xs) < 300: return -1
    xs.sort(); ys.sort(); k = len(xs) // 200
    x0, x1, y0, y1 = xs[k], xs[-1 - k], ys[k], ys[-1 - k]       # the green frame: 680 x 340 in the film, from (20, 220)
    if x1 - x0 < 200 or y1 - y0 < 100: return -1
    n = 0
    for b in range(11):
        vx = 40 + b * 58 + 23; vy = 390
        sx = int(x0 + (vx - 20) * (x1 - x0) / 680.0); sy = int(y0 + (vy - 220) * (y1 - y0) / 340.0)
        i = (sy * w + sx) * bpp
        if a[i] + a[i+1] + a[i+2] > 384: n |= 1 << b
    return n
try: print(frame_no(load(sys.argv[1])))
except Exception: print(-1)
PY
}

PID_SF=emu-scrub-frame-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_SF

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the video)" 0; finish; fi
# The film of stu8_export_return.sh: grey, with its own frame number on every frame as eleven boxes inside a green
# frame (box k white when bit k of the number is set). 30 frames a second, a keyframe every 30 frames.
BITS=""
for k in 0 1 2 3 4 5 6 7 8 9 10; do
    BITS="$BITS,drawbox=x=$((40 + k * 58)):y=240:w=46:h=300:color=white:t=fill:enable='gte(mod(n\,$((2 << k)))\,$((1 << k)))'"
done
ffmpeg -loglevel error -y -f lavfi -i color=c=0x808080:size=720x1280:rate=30:duration=40 \
    -vf "drawbox=x=0:y=200:w=720:h=380:color=black:t=fill,drawbox=x=20:y=220:w=680:h=340:color=0x00FF00:t=8$BITS" \
    -c:v libx264 -pix_fmt yuv420p -g 30 -keyint_min 30 -sc_threshold 0 /tmp/sf_main.mp4 \
  || { result "make the video" 0; finish; }
adb push /tmp/sf_main.mp4 /data/local/tmp/sf_main.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/sf_main.mp4

python3 - /tmp/sf_project.json <<'PY'
import json, sys
main = {"id": "sf-main-0000-4000-8000-000000000001", "sourceUri": "project://main.mp4", "inPointMs": 0,
        "outPointMs": 40000, "sourceDurationMs": 40000, "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0,
        "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
d = {"schemaVersion": 7, "id": "emu-scrub-frame-0001", "name": "Scrub frame", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [main], "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/sf_project.json /data/local/tmp/sf_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sf_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sf_main.mp4 $P/main.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_SF" --ez stu5a_timing_trace true >/dev/null
settle 12
dump; if has "Got it"; then tap_text "Got it" >/dev/null; settle 2; dump; fi
shot sf_open
F_OPEN=$(frame sf_open)

# The timeline: the film's own track is the band of pictures under the ruler (about 100 px under the view's top on
# this 1080 x 2220 phone at density 315). A finger dragged along it scrubs the film under the playhead in the middle.
TL=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "editor_timeline_view" | head -1 | grep -o -E '\([0-9, ]+\)' | tr -d '(),')
set -- $TL
[ $# = 4 ] || { shot sf_no_timeline; result "the timeline is found" 0; finish; }
BY=$(( $2 + 105 ))
echo "the timeline is at $TL; the finger drags along y=$BY; the film opens on frame $F_OPEN"
result "the frame number can be read off the opening picture (frame $F_OPEN)" "$(is "0 <= $F_OPEN <= 2")"

adb shell input motionevent CANCEL 1 1 2>&1 | grep -qi "unknown command" && { result "input motionevent on this emulator" 0; finish; }

# ── 1. the finger pauses, drags, then rests where it is ───────────────────────────────────────────────────────────
# 363 px to the left is about 3.7 s of film at the opening zoom: frame 110 or so, well between keyframes 90 and 120.
adb shell "input motionevent DOWN 800 $BY; input motionevent MOVE 700 $BY; input motionevent MOVE 560 $BY; input motionevent MOVE 437 $BY; sleep 9; input motionevent UP 437 $BY" &
GEST=$!
# The four events take about 5 s here (the last move landed 5 s after the gesture began in run 49654015142), and the
# exact frame of the last move was on screen 1.4 s after it: the picture taken at 6 s still showed the move before.
# The finger stays down 9 s after its last move, so 9 s in it has been resting for some seconds and is still down.
settle 9
shot sf_rest
F_REST=$(frame sf_rest)
wait $GEST
settle 3
shot sf_rest_lifted
F_LIFT=$(frame sf_rest_lifted)
echo "pause, drag, rest: frame $F_REST with the finger resting, frame $F_LIFT after it lifted"
result "a finger that paused on the film before it moved still scrubs (frame $F_REST; before the fix the film stayed on frame 0)" "$(is "$F_REST >= 45 and $F_LIFT >= 45")"
result "with the finger resting on the timeline the picture is a frame between keyframes (frame $F_REST; every 30th is a keyframe)" \
    "$(is "$F_REST >= 45 and $F_REST % 30 != 0")"
result "the frame shown while the finger rests is the frame shown after it lifts (frame $F_REST, then $F_LIFT)" \
    "$(is "$F_REST >= 45 and $F_REST == $F_LIFT")"

# ── 2. a slow drag: pictures taken while the finger moves ─────────────────────────────────────────────────────────
# 900 px in 16 s: about 0.57 s of film each second, 274 frames in all.
adb shell input swipe 1000 "$BY" 100 "$BY" 16000 &
GEST=$!
# The three pictures first, their frame numbers after the drag: reading a number off a picture takes seconds here,
# and read in between, the third picture was taken as the drag ended (run 49652884456).
settle 3; shot sf_slow_1
settle 2; shot sf_slow_2
settle 2; shot sf_slow_3
T_SHOT3=$(date +%s.%N)
wait $GEST
echo "the drag went on for $(python3 -c "import time; print(round(time.time() - $T_SHOT3, 1))") s after the third picture"
F1=$(frame sf_slow_1); F2=$(frame sf_slow_2); F3=$(frame sf_slow_3)
settle 3
shot sf_slow_lifted
F4=$(frame sf_slow_lifted)
echo "slow drag: frames $F1, $F2, $F3 while the finger moved; frame $F4 after it lifted"
BETWEEN=$(python3 -c "print(sum(1 for f in ($F1, $F2, $F3) if f > 0 and f % 30 != 0))" 2>/dev/null)
result "the frame number can be read off the three pictures taken during the slow drag ($F1, $F2, $F3)" \
    "$(is "$F1 > 0 and $F2 > 0 and $F3 > 0")"
result "while the finger moves slowly the picture is frames between keyframes (${BETWEEN:-0} of the three; before, a drag showed keyframes only)" \
    "$(is "${BETWEEN:-0} >= 2")"
result "and the picture follows the finger: each is later than the one before ($F1, $F2, $F3)" "$(is "$F_LIFT <= $F1 < $F2 < $F3")"
result "after the finger lifts the picture is where the drag ended (frame $F4: after frame $F3, and 200 to 340 frames on from frame $F_LIFT)" \
    "$(is "$F3 <= $F4 and $F_LIFT + 200 <= $F4 <= $F_LIFT + 340")"

adb logcat -d -s PreviewTiming:I > "$OUT/sf_timing_log.txt"
echo "seeks the player was sent: $(grep -c 'discontinuity reason=1' "$OUT/sf_timing_log.txt")"
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
