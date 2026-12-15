#!/usr/bin/env bash
# STU-5q (owner, 12-03 to 12-13: transitions between pictures do not show while the film plays): PICTURES BLEND WHILE
# THE FILM PLAYS, on the emulator.
#
# Three plain-coloured PICTURES, red | blue | green, an 8 s shader blend (cross dissolve) between the first two and an
# 8 s ordinary dissolve between the last two, the clips overlapping at a blend (the export's way):
#   red 0-14 s, the first blend 6-14 s; blue to 30 s, the second blend 22-30 s; green to 36 s.
# A picture plays on the editor's own timer, which runs on the wall clock, so the check is timed from the tap on play.
# Before the fix that timer knew only the clip's end: playing, no blend was drawn (a hard cut at each clip's end), and
# the next picture started from its own first moment, so the clock stepped back by the blend's length at each cut
# (16 s after play it read 8 s) and the film ran 16 s longer than its length.
# Now the blend plays part-way on screen, the clock runs straight on, the film is over at its length, and a pause inside
# the shader blend holds it still part-way; play goes on from there.
# Prints RESULT lines and "STU5Q_PICTURE_BLEND: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU5Q_PICTURE_BLEND: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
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
secs() { python3 -c "
import sys
t = sys.argv[1] if len(sys.argv) > 1 else ''
try:
    m, s = t.split(':'); print('%.1f' % (int(m) * 60 + float(s)))
except Exception: print(-1)
" "${1:-}"; }
calc() { python3 -c "print($1)" 2>/dev/null; }                    # calc "<python expression>"
is() { python3 -c "import sys; sys.exit(0 if ($1) else 1)" 2>/dev/null && echo 1 || echo 0; }
now() { date +%s.%N; }
at() { python3 -c "import time, sys; time.sleep(max(0.0, float(sys.argv[1]) - time.time()))" "$1"; }   # at <epoch s>
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
cat > /tmp/pb_png.py <<'PY'
import struct, zlib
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
PY
# colour <label>: the film's colour in a picture of the screen, "R G B" (the middle value of the coloured points of
# the preview; the editor around it is black and grey).
colour() {
    python3 - "$(last_shot "$1")" <<'PY' 2>/dev/null
import sys
sys.path.insert(0, "/tmp")
try:
    from pb_png import load
    w, h, bpp, a = load(sys.argv[1])
except Exception:
    print("-1 -1 -1"); sys.exit()
rs = []; gs = []; bs = []
for y in range(int(h * 0.12), int(h * 0.62), 6):
    for x in range(int(w * 0.25), int(w * 0.75), 6):
        i = (y * w + x) * bpp
        r, g, b = a[i], a[i+1], a[i+2]
        if max(r, g, b) - min(r, g, b) > 50: rs.append(r); gs.append(g); bs.append(b)
if len(rs) < 200: print("-1 -1 -1"); sys.exit()
rs.sort(); gs.sort(); bs.sort(); m = len(rs) // 2
print(rs[m], gs[m], bs[m])
PY
}
# how far from the FIRST colour to the SECOND a picture is, 0 to 1. way <first channel> <second channel>
way() { python3 -c "
a, b = float('$1'), float('$2')
print('%.2f' % max(0.0, min(1.0, (160.0 - (a - b)) / 320.0)) if a >= 0 and b >= 0 else -1)
"; }
rb() { set -- $(colour "$1"); way "${1:--1}" "${3:--1}"; }   # red to blue, of a picture
bg() { set -- $(colour "$1"); way "${3:--1}" "${2:--1}"; }   # blue to green, of a picture

PID_PB=emu-picture-blend-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_PB

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the pictures)" 0; finish; fi
mk() { ffmpeg -loglevel error -y -f lavfi -i "color=c=$2:size=720x1280" -frames:v 1 "/tmp/pb_$1.png"; }
mk red 0xC82828 && mk blue 0x2828C8 && mk green 0x28C828 || { result "make the three pictures" 0; finish; }
for c in red blue green; do adb push "/tmp/pb_$c.png" "/data/local/tmp/pb_$c.png" >/dev/null; done
adb shell chmod 644 /data/local/tmp/pb_red.png /data/local/tmp/pb_blue.png /data/local/tmp/pb_green.png

python3 - /tmp/pb_project.json <<'PY'
import json, sys
def clip(n, name, ms):
    return {"id": "pb-clip-0000-4000-8000-00000000000%d" % n, "name": name, "sourceUri": "project://%s.png" % name,
            "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": 3600000, "imageClip": True, "speedMultiplier": 1.0,
            "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
            "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
d = {"schemaVersion": 7, "id": "emu-picture-blend-0001", "name": "Picture blend", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [clip(1, "red", 14000), clip(2, "blue", 24000), clip(3, "green", 14000)],
                  "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": [],
                  "clipsOverlapAtTransitions": True,
                  "transitions": [{"type": "GL_SHADER", "durationMs": 8000, "clipIndex": 0, "glTransitionId": "cross_dissolve"},
                                  {"type": "CROSS_DISSOLVE", "durationMs": 8000, "clipIndex": 1}]},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/pb_project.json /data/local/tmp/pb_project.json >/dev/null

open_film() {   # open_film <label>: the editor on the test project, from its start
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_PB" --ez stu5a_timing_trace true >/dev/null
    settle 14
    fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fresh_dump; fi
    shot "$1"
}
through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/pb_project.json $P/project.json && for c in red blue green; do run-as $PKG cp /data/local/tmp/pb_\$c.png $P/\$c.png; done"
adb logcat -c
open_film pb_open
K_OPEN=$(colour pb_open)
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '[0-9]{2}:[0-9]{2}(\.[0-9]+)?' | head -3 | tr '\n' ' '; echo "<- the clock and the length"
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
[ -n "$PLAY" ] || { shot pb_no_play_button; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; result "the play button is found" 0; finish; }
set -- $PLAY; PX=$1; PY=$2
set -- $K_OPEN; result "the film opens on the red picture (colour $K_OPEN)" "$(is "${1:--1} > 140 and ${3:--1} < 100")"

# ── the film plays through: the two blends on screen, straight on, over at its length ──────────────────────────────
# Only pictures while it plays: a screen dump while the film plays took up to half a minute (run 49667683605: a clock
# read at 17 s came back empty at 40 s and every picture after it was late). The pace comes from the editor's own trace;
# the clock is read once the film has stopped.
tap "$PX" "$PY"; T0=$(now)
at "$(calc "$T0 + 10.0")"; shot pb1_playing; A1=$(calc "round($(now) - $T0, 1)")   # the shader blend (6 to 14 s) half-way
at "$(calc "$T0 + 26.0")"; shot pb2_playing; A2=$(calc "round($(now) - $T0, 1)")   # the dissolve (22 to 30 s) half-way
at "$(calc "$T0 + 33.0")"; shot pb3_green; A3=$(calc "round($(now) - $T0, 1)")     # the green picture alone
at "$(calc "$T0 + 40.0")"; CE=$(clock); AE=$(calc "round($(now) - $T0, 1)")         # 4 s past the film's end
W1=$(rb pb1_playing); W2=$(bg pb2_playing); K3=$(colour pb3_green); SE=$(secs "$CE")
echo "playing: at $A1 s the shader blend $W1 of the way from red to blue; at $A2 s the dissolve $W2 of the way from blue to green; at $A3 s $K3"
echo "the clock read '$CE' (read by $AE s after play; the film is 36 s)"
result "the shader blend between two pictures is on screen while the film plays ($W1 of the way from red to blue at $A1 s; red alone before the fix)" \
    "$(is "0.10 < $W1 < 0.90")"
result "the dissolve between two pictures is on screen while the film plays ($W2 of the way from blue to green at $A2 s; blue alone before the fix)" \
    "$(is "0.10 < $W2 < 0.90")"
set -- $K3; result "after the second blend the green picture is up ($K3 at $A3 s; still blue before the fix)" "$(is "${2:--1} > 140 and ${3:--1} < 100")"
result "the film is over at its length: 40 s after play it has stopped at 00:36 (the clock read '$CE'; before the fix it was still playing the green picture)" \
    "$(is "$SE >= 35.0")"
adb logcat -d -s PreviewTiming:I > "$OUT/pb_timing_log.txt"
python3 - "$OUT/pb_timing_log.txt" <<'PY' | tee "$OUT/pb_timing_result.txt"
import re, sys
ticks = []; opens = []
for line in open(sys.argv[1], errors="replace"):
    m = re.search(r"^\d+-\d+ (\d+):(\d+):(\d+\.\d+) .*tick head=(-?\d+) sel=(\d+)", line)
    if m: ticks.append((int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3)), int(m.group(4))))
    o = re.search(r"blend-open seam=(\d+)", line)
    if o: opens.append(int(o.group(1)))
heads = [h for _, h in ticks]
back = max([0] + [heads[i - 1] - heads[i] for i in range(1, len(heads))])
print("STEPBACK %d %d %s" % (back, len(heads), ",".join(str(o) for o in opens) or "none"))
if len(ticks) >= 2:
    wall = ticks[-1][0] - ticks[0][0]; film = (ticks[-1][1] - ticks[0][1]) / 1000.0
    print("PACE %.2f %.2f %d %d" % (wall, film, ticks[0][1], ticks[-1][1]))
PY
SBK=$(grep STEPBACK "$OUT/pb_timing_result.txt" | tail -1); set -- ${SBK:-x -1 0 none}; BACK=$2; NT=$3; OPENS=$4
PCE=$(grep PACE "$OUT/pb_timing_result.txt" | tail -1); set -- ${PCE:-x -1 -1 -1 -1}; PW=$2; PF=$3; H0=$4; HN=$5
result "the playhead never stepped back over $NT ticks (worst $BACK ms; an app from before this fix logs no picture's ticks)" \
    "$(is "$NT >= 200 and 0 <= $BACK <= 60")"
result "the film plays at its own pace: the playhead went from $H0 to $HN ms in $PW s of wall clock ($PF s of film; 16 s more before the fix)" \
    "$(is "$HN >= 35500 and $PW > 0 and abs($PW - $PF) <= 1.0")"
result "both blends opened as the film played (seams $OPENS)" "$([ "$OPENS" = "0,1" ] && echo 1 || echo 0)"

# ── a pause inside the shader blend holds it, part-way; play goes on from there ─────────────────────────────────────
open_film pp_open
tap "$PX" "$PY"; T1=$(now)
at "$(calc "$T1 + 10.0")"; tap "$PX" "$PY"           # the film near 10 s
shot pp_atonce
settle 2
shot pp_paused; C1=$(clock)
settle 6
shot pp_later; C2=$(clock)
W0=$(rb pp_atonce); WP=$(rb pp_paused); WL=$(rb pp_later); S1=$(secs "$C1")
echo "paused: clock $C1 then $C2; red to blue $W0 at the pause, $WP paused, $WL six seconds later"
adb logcat -d | grep -o "Pause inside a blend: .*" | tail -1
result "the film was paused inside the shader blend (the clock read $C1; the blend is 00:06 to 00:14)" "$(is "6.0 <= $S1 < 14.0")"
result "paused, the picture is part-way through the blend ($WP of the way from red to blue; the red picture alone before the fix)" \
    "$(is "0.04 < $WP < 0.96")"
result "at the moment of the pause the picture is part-way too ($W0 of the way)" "$(is "0.04 < $W0 < 0.96")"
STILL=$(is "0.04 < $WP and abs($WL - $WP) <= 0.04"); [ -n "$C1" ] && [ "$C1" = "$C2" ] || STILL=0
result "six seconds later the paused blend has not moved ($WP then $WL) and the clock stands still ($C1 then $C2)" "$STILL"
result "the clock is on the blend moment the picture shows (clock $(calc "round(($S1 - 6.0) / 8.0, 2)") of the way and up to a second more, picture $WP)" \
    "$(is "$WP >= 0 and -0.06 <= $WP - ($S1 - 6.0) / 8.0 <= 0.185")"
tap "$PX" "$PY"
shot pp_resumed
settle 2
shot pp_moving
WR=$(rb pp_resumed); WM=$(rb pp_moving)
echo "resumed: red to blue $WR, two seconds on $WM (it rested at $WL)"
result "after play the blend goes on from where it rested, it does not start over ($WL then $WR)" "$(is "0.04 < $WR and $WR >= $WL - 0.04")"
result "and it moves on toward the blue picture ($WR then $WM)" "$(is "$WM > $WR + 0.04")"
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
adb shell am force-stop "$PKG"
finish
