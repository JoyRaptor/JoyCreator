#!/usr/bin/env bash
# STU-8d (owner, 12-03 to 12-13: "pause does not pause"): A PAUSE INSIDE A BLEND HOLDS, on the emulator.
#
# Three plain-coloured clips, red | blue | green, with an 8 s shader blend (cross dissolve) between the first two and
# an 8 s ordinary dissolve between the last two. A plain colour makes the picture readable: half-way from red to blue
# is purple, and how blue it is says how far the blend has run.
#   red  0-14 s, the first blend 6-14 s; blue to 30 s, the second blend 22-30 s; green to 36 s.
# The film is paused inside the first blend. Before the fix the shader blend ran off a wall-clock animation of its own:
#   - with the phone's animations switched off (as this emulator runs, run.sh) it was over at its first frame, so the
#     blend was never seen and the film jumped its whole length ahead (run 49615201396: paused "inside" it, the
#     picture was the blue clip alone and the clock read 00:16);
#   - with animations on (stu8_blend_pause_anim.sh runs this same check that way) a pause did not stop it: the picture
#     ran on to the blue clip and the clock hopped there.
# Now the blend follows the film's own clock: the picture stands still part-way, the clock stands still, and the
# clock is on the blend moment the picture shows. Play goes on from there.
# Then the same inside the second blend, where the clock text and everything timed to it used to run 6 s ahead (the
# clip's own start counted twice) for as long as the blend played.
# Prints RESULT lines and "STU8_BLEND_PAUSE: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_BLEND_PAUSE: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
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
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
# fast_shot <name>: the screen captured ON the emulator, raw, into a file there; nothing is copied off yet. A picture
# copied off before the pause put the pause past the blend: the phone's PNG took about 4 s (run 49668759668: the picture
# at 9.8 s, the pause 7.5 s later), and sent raw the copy itself took 3.9 s (run 49671896678: the playhead at 7 s, the
# pause at 14 s). pull_shots copies them off and makes the PNGs, numbered in the order they were taken.
FAST_PENDING=""
fast_shot() {
    SHOTN=$((SHOTN + 1))
    local name
    name=$(printf '%02d_%s' "$SHOTN" "$1")
    adb shell screencap "/data/local/tmp/bp_$name.raw"
    FAST_PENDING="$FAST_PENDING $name"
}
pull_shots() {
    local name
    for name in $FAST_PENDING; do
        adb exec-out cat "/data/local/tmp/bp_$name.raw" > /tmp/bp_raw.bin
        adb shell rm -f "/data/local/tmp/bp_$name.raw"
        to_png /tmp/bp_raw.bin "$OUT/$name.png"
    done
    FAST_PENDING=""
}
to_png() {
    local f="$2"
    python3 - "$1" "$f" <<'PY'
import struct, sys, zlib
d = open(sys.argv[1], "rb").read()
w, h, fmt = struct.unpack("<III", d[:12])
hdr = 12 if len(d) - 12 == w * h * 4 else 16   # Android 11 and later add a colour space word
px = d[hdr:hdr + w * h * 4]
if w <= 0 or h <= 0 or len(px) != w * h * 4: sys.exit(0)
rows = b"".join(b"\x00" + px[y * w * 4:(y + 1) * w * 4] for y in range(h))
def chunk(t, b): return struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b) & 0xffffffff)
open(sys.argv[2], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                              + chunk(b"IDAT", zlib.compress(rows, 1)) + chunk(b"IEND", b""))
PY
    echo "shot $f ($(stat -c %s "$f" 2>/dev/null || echo 0) bytes, taken on the emulator)"
    [ -s "$f" ] || { rm -f "$f"; dead_device "shot $f"; }
}
# wait_head <ms>: until the film's own playhead (the editor's trace, one line a tick) has reached that time. The wall
# clock will not do: the runner's pace varies, and a pace measured over the first stretch takes the start-up in (0.79
# in run 49653769088, where a pause timed that way landed on a blend's last moment). The trace is read AS IT IS
# WRITTEN: reading the whole log again for every look took seconds a time (run 49656748216: asked for 23 s, the first
# look that saw it read 29.8 s). The reader writes to a file that is looked at ten times a second: piped into the
# look, the wait lasted until the reader itself quit, its whole 45 s (run 49660115613: both pauses landed at the film's
# end). The first line is the log's last line from BEFORE the wait and is not read. Gives up after 45 s.
wait_head() {
    local f="$OUT/head_follow.txt" n=0
    : > "$f"
    adb logcat -T 1 -s PreviewTiming:I > "$f" 2>/dev/null &
    local reader=$!
    HEAD_NOW=""
    while [ $n -lt 450 ]; do
        HEAD_NOW=$(grep -o 'tick head=[0-9]*' "$f" | tail -n +2 | cut -d= -f2 | awk -v w="$1" '$1 + 0 >= w + 0 { print; exit }')
        [ -n "$HEAD_NOW" ] && break
        sleep 0.1; n=$((n + 1))
    done
    kill "$reader" 2>/dev/null; wait "$reader" 2>/dev/null
    [ -n "$HEAD_NOW" ]
}
# colour <label>: the film's colour in a picture of the screen, "R G B" (the middle value of the coloured points of
# the preview; the editor around it is black and grey).
cat > /tmp/bp_png.py <<'PY'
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
colour() {
    python3 - "$(last_shot "$1")" <<'PY' 2>/dev/null
import sys
sys.path.insert(0, "/tmp")
try:
    from bp_png import load
    w, h, bpp, a = load(sys.argv[1])
except Exception:
    print("-1 -1 -1"); sys.exit()
rs = []; gs = []; bs = []
for y in range(int(h * 0.12), int(h * 0.62), 6):                 # the preview, away from the bars above and below
    for x in range(int(w * 0.25), int(w * 0.75), 6):
        i = (y * w + x) * bpp
        r, g, b = a[i], a[i+1], a[i+2]
        if max(r, g, b) - min(r, g, b) > 50: rs.append(r); gs.append(g); bs.append(b)
if len(rs) < 200: print("-1 -1 -1"); sys.exit()
rs.sort(); gs.sort(); bs.sort(); m = len(rs) // 2
print(rs[m], gs[m], bs[m])
PY
}
# around <label>: how SOLID the window is beside the picture, 0 to 255 (the strip left of this upright film, where the
# editor draws its dark hatching). A picture of the screen is see-through (0) where the window has a hole in it and
# nothing lies behind; a picture viewer shows that white, a screen black. -1: the picture could not be read.
around() {
    python3 - "$(last_shot "$1")" <<'PY' 2>/dev/null
import sys
sys.path.insert(0, "/tmp")
try:
    from bp_png import load
    w, h, bpp, a = load(sys.argv[1])
except Exception:
    print(-1); sys.exit()
n = 0; total = 0
for y in range(int(h * 0.15), int(h * 0.70), 8):
    for x in range(int(w * 0.02), int(w * 0.09), 4):
        i = (y * w + x) * bpp
        total += a[i+3] if bpp == 4 else 255; n += 1
print(total // n if n else -1)
PY
}
# how far from the FIRST colour to the SECOND a picture is, 0 to 1: the two channels' difference, so that a darker or
# lighter picture reads the same. way <first channel> <second channel>
way() { python3 -c "
a, b = float('$1'), float('$2')
print('%.2f' % max(0.0, min(1.0, (160.0 - (a - b)) / 320.0)) if a >= 0 and b >= 0 else -1)
"; }

PID_BP=emu-blend-pause-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_BP

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the clips)" 0; finish; fi
mk() { ffmpeg -loglevel error -y -f lavfi -i "color=c=$2:size=720x1280:rate=30:duration=$3" -c:v libx264 -pix_fmt yuv420p -g 30 "/tmp/bp_$1.mp4"; }
mk red 0xC82828 14 && mk blue 0x2828C8 24 && mk green 0x28C828 14 || { result "make the three clips" 0; finish; }
for c in red blue green; do adb push "/tmp/bp_$c.mp4" "/data/local/tmp/bp_$c.mp4" >/dev/null; done
adb shell chmod 644 /data/local/tmp/bp_red.mp4 /data/local/tmp/bp_blue.mp4 /data/local/tmp/bp_green.mp4

python3 - /tmp/bp_project.json <<'PY'
import json, sys
def clip(n, name, ms):
    return {"id": "bp-clip-0000-4000-8000-00000000000%d" % n, "name": name, "sourceUri": "project://%s.mp4" % name,
            "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": ms, "speedMultiplier": 1.0, "audioMuted": True,
            "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
            "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
d = {"schemaVersion": 7, "id": "emu-blend-pause-0001", "name": "Blend pause", "createdAt": 1795889329454,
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
adb push /tmp/bp_project.json /data/local/tmp/bp_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/bp_project.json $P/project.json && for c in red blue green; do run-as $PKG cp /data/local/tmp/bp_\$c.mp4 $P/\$c.mp4; done"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_BP" --ez stu5a_timing_trace true >/dev/null
settle 14
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi
shot bp_open
C_OPEN=$(clock); K_OPEN=$(colour bp_open); A_OPEN=$(around bp_open)
cp /tmp/ui.xml "$OUT/bp_open_ui.xml" 2>/dev/null; adb shell dumpsys SurfaceFlinger --list > "$OUT/bp_open_layers.txt" 2>/dev/null
echo "opened: clock $C_OPEN, the film's colour $K_OPEN (red is about 200 40 40)"
fresh_dump
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '[0-9]{2}:[0-9]{2}(\.[0-9]+)?' | head -3 | tr '\n' ' '; echo "<- the clock and the length"
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
[ -n "$PLAY" ] || { shot bp_no_play_button; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; result "the play button is found" 0; finish; }
set -- $PLAY; PX=$1; PY=$2
set -- $K_OPEN; result "the film opens on the red clip (colour $K_OPEN)" "$(is "${1:--1} > 140 and ${3:--1} < 100")"

# ── the first blend (a shader blend): pause inside it ─────────────────────────────────────────────────────────────
T_PLAY=$(now)
tap "$PX" "$PY"
wait_head 6200                                 # the blend runs from 6 to 14 s; from 7000 the slow picture below put the
                                               # pause past it (00:14 in runs 49742369060 and 49739481634, both builds)
fast_shot bp1_playing                          # for the record: the shader blend may not be drawn yet (STU-8aa)
tap "$PX" "$PY"; T_PAUSE=$(now)                # the tap lands about 10 s in (run 49674520827: 00:10 and 00:11)
fast_shot bp1_atonce                           # the moment of the pause itself
pull_shots
K0=$(colour bp1_atonce); set -- $K0; W0=$(way "${1:--1}" "${3:--1}"); A0=$(around bp1_atonce)
settle 2                                       # the paused picture is drawn from the exact frames: give it its time
shot bp1_paused
# every view of the paused moment, shown or not. Not before the pause: it takes seconds, and between the picture of the
# blend playing and the pause it put the pause past the blend (run 49665710708: asked at 10 s, it landed at 18 s).
adb shell dumpsys activity top > "$OUT/bp1_paused_views.txt" 2>/dev/null
K1=$(colour bp1_paused); A1=$(around bp1_paused)
C1=$(clock)
# For STU-8z (white around the picture while a shader blend shows): what is on screen and what is behind it.
cp /tmp/ui.xml "$OUT/bp1_paused_ui.xml" 2>/dev/null; adb shell dumpsys SurfaceFlinger --list > "$OUT/bp1_paused_layers.txt" 2>/dev/null
settle 10                                      # longer than what was left of the blend
shot bp1_later
K2=$(colour bp1_later)
C2=$(clock)
S1=$(secs "$C1"); S2=$(secs "$C2")
set -- $K1; W1=$(way "${1:--1}" "${3:--1}"); set -- $K2; W2=$(way "${1:--1}" "${3:--1}")
PACE=$(calc "max(0.5, min(1.5, $S1 / max(0.1, $T_PAUSE - $T_PLAY)))")
echo "first pause: clock $C1 then $C2; colour $K1 then $K2; from red to blue $W1 then $W2; the film ran at $PACE of the wall clock"
echo "at the pause itself: colour $K0, from red to blue $W0"
KP=$(colour bp1_playing); set -- $KP; WP=$(way "${1:--1}" "${3:--1}"); AP=$(around bp1_playing)
# Not judged: on the emulator the shader blend is first drawn 1.4 to 3.6 s after it opens (STU-8aa, runs 49671896678,
# 49676371265), so a picture this early may show the outgoing clip alone. The blend PLAYING is judged after the resume.
echo "while it played, before the pause (the playhead read ${HEAD_NOW:-nothing} ms): colour $KP, from red to blue $WP; beside the picture the window is $AP solid"
adb logcat -d | grep -o "Pause inside a blend: .*" | tail -1
result "the film was paused inside the first blend (the clock read $C1; the blend is 00:06 to 00:14)" "$(is "6.0 <= $S1 < 14.0")"
result "the picture is part-way through the blend, not one clip alone ($W1 of the way from red to blue)" "$(is "0.04 < $W1 < 0.96")"
result "ten seconds later the picture has not moved on ($W1 then $W2; before the fix it ran on to the blue clip)" "$(is "$W1 >= 0 and abs($W2 - $W1) <= 0.04")"
result "the clock stands still ($C1 then $C2; before the fix it hopped to the next clip)" "$([ -n "$C1" ] && [ "$C1" = "$C2" ] && echo 1 || echo 0)"
# The clock text is in whole seconds, rounded down: the picture may be up to a second (0.125 of this blend) on from it.
result "the clock is on the blend moment the picture shows (clock $(calc "round(($S1 - 6.0) / 8.0, 2)") of the way and up to a second more, picture $W1)" \
    "$(is "$W1 >= 0 and -0.06 <= $W1 - ($S1 - 6.0) / 8.0 <= 0.185")"
# STU-8z: the paused blend is drawn on the surface the running blend drew on. Taken down and put up again at the
# pause, the preview was blank in between (run 49648485350: the picture taken at the pause was all white).
# The moment of the pause is part of the blend too: the running blend's picture stands until the paused one is drawn.
# It was taken down first: the outgoing clip alone showed (run 49653769088: red, 0.00 of the way), or nothing at all
# (run 49648485350: the whole preview white).
result "at the moment of the pause the picture is still part-way through the blend ($W0 of the way; one clip alone or a blank before the fix)" \
    "$(is "0.04 < $W0 < 0.96")"
# And the preview AROUND the picture stays the editor's own: while a shader blend showed, the window had a hole
# there too (run 49653769088: solid 255 when the film opened, 0 paused inside the blend).
result "beside the picture the window is solid, not a hole, before the pause, at the pause itself and paused (255 is solid: $A_OPEN when the film opened, then $AP, $A0 and $A1)" \
    "$(is "$A_OPEN >= 250 and $AP >= 250 and $A0 >= 250 and $A1 >= 250")"
N_SURF=$(adb logcat -d | grep -c "transition surface up")
# STU-8aa: how long after the shader blend opened its first frame was drawn (the app's own line), judged; and, for the
# record, when both clips started moving in it. Until the first frame the preview showed the outgoing clip alone; the
# export blends from the first moment.
LATES=$(adb logcat -d -s PreviewTiming:I | grep -o "blend-first-frame seam=0 lateMs=[0-9]*" | grep -o "[0-9]*$" | tr '\n' ' ')
LATE=$(echo $LATES | tr ' ' '\n' | sort -n | tail -1)
echo "the shader blend's first frame was drawn ${LATES:-?}ms after it opened and after the resume inside it (STU-8aa)"
adb logcat -d | python3 -c '
import re, sys
t = {}
for l in sys.stdin:
    m = re.match(r"\d+-\d+ (\d+):(\d+):(\d+\.\d+)", l)
    if not m: continue
    s = int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3))
    if "blend-open seam=0" in l and "open" not in t: t["open"] = s
    if "GL live blend ENGAGED seam=0" in l and "drawn" not in t: t["drawn"] = s
if len(t) == 2: print("both clips moved in the blend %.1f s after it opened (for the record)" % (t["drawn"] - t["open"]))
else: print("the shader blend opening or its moving start is not in the log")
'
result "the shader blend's first frame is drawn within 300 ms of it opening, and of play going on inside it (${LATES:-not logged}ms)" \
    "$([ -n "$LATE" ] && [ "$LATE" -le 300 ] && echo 1 || echo 0)"
result "the shader blend's drawing surface went up once and stayed up through the pause (it went up $N_SURF times; an app from before 12-15 does not say)" \
    "$([ "$N_SURF" = 1 ] && echo 1 || echo 0)"

# ── play goes on from there ───────────────────────────────────────────────────────────────────────────────────────
T_PLAY2=$(now)
tap "$PX" "$PY"
fast_shot bp1_resumed                          # as soon as a picture can be taken (the phone's PNG takes ~4 s here)
# The shader blend as it PLAYS (it is drawn by now: it was drawn at the pause): a second later, still before 14 s.
settle 1
fast_shot bp1_replaying
pull_shots                                     # both resumed pictures, after they were taken
K3=$(colour bp1_resumed); set -- $K3; W3=$(way "${1:--1}" "${3:--1}")
echo "resumed: colour $K3, from red to blue $W3 (it rested at $W2)"
result "after play the blend goes on from where it rested, it does not start over ($W2 then $W3)" "$(is "$W3 >= $W2 - 0.04")"
KR=$(colour bp1_replaying); set -- $KR; WR=$(way "${1:--1}" "${3:--1}"); AR=$(around bp1_replaying)
echo "playing on: colour $KR, from red to blue $WR; beside the picture the window is $AR solid"
result "while the shader blend plays it is on screen: the picture is part-way from red to blue ($WR of the way)" "$(is "0.04 < $WR < 0.96")"
result "and beside the playing blend the window is solid, not a hole ($AR; 255 is solid)" "$(is "$AR >= 250")"

# ── the second blend (an ordinary dissolve), 22 to 30 s: pause inside it ──────────────────────────────────────────
# STU-8y: the dissolve as it PLAYS, taken before any pause in it. Taken just after play went on from a pause, the
# picture was still the paused one (right on any app: run 49665710708, on the app from before the fix, 243 of 240).
wait_head 23500                                # the dissolve runs from 22 to 30 s (at 22.5 s it was only 0.07 of the way)
fast_shot bp2_midplay
echo "the playhead read ${HEAD_NOW:-nothing} ms when the playing dissolve was taken; the pause follows at once"
tap "$PX" "$PY"                                # the tap lands about 26 s in
fast_shot bp2_atonce                           # for the record, not judged: the dissolve as it PLAYED
pull_shots
K40=$(colour bp2_atonce); set -- $K40; W40=$(way "${3:--1}" "${2:--1}")
settle 2
shot bp2_paused
K4=$(colour bp2_paused)
C3=$(clock)
settle 8
shot bp2_later
K5=$(colour bp2_later)
C4=$(clock)
S3=$(secs "$C3")
set -- $K4; W4=$(way "${3:--1}" "${2:--1}"); set -- $K5; W5=$(way "${3:--1}" "${2:--1}")
echo "second pause: clock $C3 then $C4; colour $K4 then $K5; from blue to green $W4 then $W5"
echo "at the pause itself (the dissolve as it played): colour $K40, from blue to green $W40"
adb logcat -d | grep -o "Pause inside a blend: .*" | tail -1
result "the film was paused inside the second blend (the clock read $C3; the blend is 00:22 to 00:30)" "$(is "22.0 <= $S3 < 30.0")"
result "the picture is part-way through the dissolve ($W4 of the way from blue to green)" "$(is "0.04 < $W4 < 0.96")"
result "eight seconds later the picture has not moved ($W4 then $W5)" "$(is "$W4 >= 0 and abs($W5 - $W4) <= 0.04")"
result "the clock stands still ($C3 then $C4)" "$([ -n "$C3" ] && [ "$C3" = "$C4" ] && echo 1 || echo 0)"

# The editor's own trace, one line per tick of the playhead: head = the playhead on the timeline, abs = the time the
# clock text and everything timed to it were given (an app from before this fix does not print abs).
adb logcat -d -s PreviewTiming:I > "$OUT/bp_timing_log.txt"
python3 - "$OUT/bp_timing_log.txt" "$S3" <<'PY' | tee "$OUT/bp_timing_result.txt"
import re, sys
ticks = []
for line in open(sys.argv[1], errors="replace"):
    m = re.search(r"tick head=(-?\d+) sel=(\d+) blend=(\w+)(?: pos=(-?\d+))?(?: abs=(-?\d+))?", line)
    if m: ticks.append((int(m.group(1)), int(m.group(2)), m.group(3) == "true", m.group(5)))
second = [t for t in ticks if t[2] and t[1] == 1]
print("ticks logged: %d, of them inside the second blend: %d" % (len(ticks), len(second)))
shown = float(sys.argv[2])
if second:
    last = second[-1][0] / 1000.0
    print("CLOCKVSHEAD %.1f %.1f" % (shown, last))
with_abs = [t for t in second if t[3] is not None]
if with_abs:
    worst = max(abs(int(t[3]) - t[0]) for t in with_abs)
    print("ABSVSHEAD %d %d" % (worst, len(with_abs)))
PY
CVH=$(grep CLOCKVSHEAD "$OUT/bp_timing_result.txt" | tail -1); AVH=$(grep ABSVSHEAD "$OUT/bp_timing_result.txt" | tail -1)
set -- ${CVH:-x -1 -1}; TXT=$2; HEAD=$3
result "paused inside the second blend, the clock text is the playhead's time, to within a second (text $TXT s, playhead $HEAD s; 6 s ahead before the fix)" \
    "$(is "$HEAD >= 0 and abs($TXT - $HEAD) <= 1.0")"
set -- ${AVH:-x -1 0}; WORST=$2; NABS=$3
result "while the second blend plays, the clock's time stays with the playhead (worst $WORST ms apart over $NABS ticks; an app from before the fix does not say)" \
    "$(is "$NABS >= 5 and 0 <= $WORST <= 60")"

# ── STU-8y: the dissolve as it PLAYS (taken before the second pause) ──────────────────────────────────────────────────────────────────────────────
# Blue is 42 39 201 and green 41 200 40: green + blue is 240 for both, and for every true mix of the two. The playing
# dissolve faded the outgoing clip out AND the incoming one in over it, so part-way it came out darker (about 180
# half-way); the paused one was right.
tap "$PX" "$PY"
shot bp2_playing                               # after the pause, for the record
K7=$(colour bp2_playing); set -- $K7; SUM7=$(calc "${2:--1} + ${3:--1}")
K6=$(colour bp2_midplay); set -- $K6; SUM6=$(calc "${2:--1} + ${3:--1}"); W6=$(way "${3:--1}" "${2:--1}")
set -- $K4; SUM4=$(calc "${2:--1} + ${3:--1}")
echo "the dissolve playing, before the pause: colour $K6, $W6 of the way; green + blue $SUM6 (paused it was $SUM4, playing on after the pause $SUM7; a true mix is 240)"
result "the dissolve is part-way when the picture of it playing is taken ($W6 of the way from blue to green)" "$(is "0.10 < $W6 < 0.90")"
# The old drawing faded the outgoing clip out AND the incoming one in over it: green + blue was 240 (1 - p + p^2) at p
# of the way (183 measured half-way, run 49668843407), under 222 from 0.08 to 0.92 of the way.
result "a dissolve that plays is as bright as the export's mix (green + blue $SUM6 of 240; the old drawing gives $(calc "round(240 * (1 - $W6 + $W6 * $W6))") at $W6 of the way)" \
    "$(is "$SUM6 >= 222")"

adb logcat -d | grep -E "GL live blend|Pause rests on the picture|Next clip without playing on" | tail -6
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
