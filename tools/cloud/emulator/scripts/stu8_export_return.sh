# STU-8c: AFTER AN EXPORT THE PREVIEW IS STILL ON THE PLAYHEAD, on the emulator (sourced by run.sh).
# Owner 12-13: "after a cancelled one-frame export the preview shows frame 1". A project with one 40 s video that
# shows its own frame number as a row of boxes (so a picture can be read back to the exact frame). The film plays some seconds and is paused; a picture of the preview is
# taken; one frame is exported from the editor's own Export button; back in the editor a second picture is taken.
# The clock must read the same, and the second picture must show the PLAYHEAD's frame (the moment the editor's
# clock was on when the export took the player away), not the film's first frame. The picture taken at opening is
# the yardstick: paused and opening must differ, or the comparison could not see a jump at all.
# It also drives a whole export from the editor with the "every edit redraws" pulse (STU-8a) in place.
# STU-8c, 12-15 (the paused frame): the exported image is fetched and its frame number read too. Three pictures must
# be ONE frame: the picture the film was paused on, the picture after the export, and the exported image. Before the
# fix they were three different frames (151, 168 and 165 in run 49582524637): the picture was the last frame the
# slow decoder drew, the playhead was the player's clock, and the export's time was the playhead cut to tenths.
# Prints RESULT lines and "STU8_EXPORT_RETURN: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_EXPORT_RETURN: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
clock() {   # clock <label>: the transport clock's text (the first mm:ss text on screen), from a fresh dump
    dump "$1" >/dev/null 2>&1
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '[0-9]{2}:[0-9]{2}(\.[0-9]+)?' | head -1
}

# fresh_dump: a screen dump that cannot hand back the PREVIOUS screen. The export dialog has an animated Joybot, the
# dump then fails ("could not get idle state") and lib.sh's dump re-reads the file of the screen before.
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
PNG_LIB=$(cat <<'PY'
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
PY
)

PID_ER=emu-export-return-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_ER

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the video)" 0; finish; fi
# A grey film that WRITES ITS OWN FRAME NUMBER on every frame: inside a green frame, eleven boxes, box k white when
# bit k of the frame number is set (frame 149 and frame 150 differ in three boxes). The check reads the number back
# from a screenshot, so "the same frame" is counted in frames and not judged by eye or by an average of colours
# (run 49560330679: the picture came back one frame late, across a second boundary, and an average could not say so).
BITS=""
for k in 0 1 2 3 4 5 6 7 8 9 10; do
    BITS="$BITS,drawbox=x=$((40 + k * 58)):y=240:w=46:h=300:color=white:t=fill:enable='gte(mod(n\,$((2 << k)))\,$((1 << k)))'"
done
ffmpeg -loglevel error -y -f lavfi -i color=c=0x808080:size=720x1280:rate=30:duration=40 \
    -vf "drawbox=x=0:y=200:w=720:h=380:color=black:t=fill,drawbox=x=20:y=220:w=680:h=340:color=0x00FF00:t=8$BITS" \
    -c:v libx264 -pix_fmt yuv420p -g 30 /tmp/er_main.mp4 \
  || { result "make the video" 0; finish; }
adb push /tmp/er_main.mp4 /data/local/tmp/er_main.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/er_main.mp4

# STU-8e: stu8_export_return_loop.sh sets ER_SPEED, ER_OUT and ER_LOOP_AFTER (a sped-up clip with a NORMAL loop after it,
# paused in a later pass). Unset, the project is the plain 40 s film this check was written for.
ER_SPEED=${ER_SPEED:-1.0}; ER_OUT=${ER_OUT:-40000}; ER_LOOP_AFTER=${ER_LOOP_AFTER:-0}
python3 - /tmp/er_project.json "$ER_SPEED" "$ER_OUT" "$ER_LOOP_AFTER" <<'PY'
import json, sys
speed, out, loop_after = float(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
main = {"id": "er-main-0000-4000-8000-000000000001", "sourceUri": "project://main.mp4", "inPointMs": 0,
        "outPointMs": out, "sourceDurationMs": 40000, "speedMultiplier": speed, "audioMuted": True, "volumeLevel": 1.0,
        "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
if loop_after > 0:
    main.update({"loopMode": 1, "loopBeforeMs": 0, "loopAfterMs": loop_after})
d = {"schemaVersion": 7, "id": "emu-export-return-0001", "name": "Export return", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [main], "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/er_project.json /data/local/tmp/er_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/er_project.json $P/project.json && run-as $PKG cp /data/local/tmp/er_main.mp4 $P/main.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_ER" >/dev/null
settle 12
dump; if has "Got it"; then tap_text "Got it" >/dev/null; settle 2; fi
shot er_open
echo "CLOCK open: $(clock er_open)"

# ── play some seconds, pause ──────────────────────────────────────────────────────────────────────────────────
dump
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
EXPORT=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_export" | head -1)
[ -n "$PLAY" ] || { shot er_no_play_button; result "the play button is found" 0; finish; }
[ -n "$EXPORT" ] || { shot er_no_export_button; result "the Export button is found" 0; finish; }
tap $PLAY
settle ${ER_PLAY_S:-4}
tap $PLAY          # by its place: a dump while the film plays takes ten seconds, and the film runs on meanwhile
settle 5
shot er_paused
C1=$(clock er_paused)
echo "CLOCK paused: $C1"
# STU-8e: where the editor's playhead rests after the pause (its own log line), read before anything else moves it.
TL_PAUSED=$(adb logcat -d | grep -o "Loop playhead (gapless): pos=[0-9]* vPos=[0-9]* clipStart=[0-9]* tlMs=[0-9]*" | tail -1 | grep -o "tlMs=[0-9]*" | cut -d= -f2)
echo "the playhead after the pause: ${TL_PAUSED:-not logged} ms"

if [ "${ER_MODE:-export}" = home ]; then
# STU-8e (ER_MODE=home): leave the app with Home and come back to the SAME editor (brought to the front, not opened
# again): the player is released when the editor stops and the engine seeks back to the position it saved.
key KEYCODE_HOME
settle 6
adb shell am start -n "$EDITOR" -f 0x20000 >/dev/null
else
# ── export one frame from the editor's own Export button ──────────────────────────────────────────────────────
# The dialog cannot be dumped (animated Joybot), so: the box by its place on this emulator's 1080x2220 screen, checked
# in a picture; "Export Now" by its colour, wherever the dialog put it after the box was ticked.
tap $EXPORT
settle 4
shot er_export_dialog
tap 250 1591       # "Export single frame (image)": the box is at 106-140 x 1575-1608, the label to its right
settle 3
shot er_export_ticked
# Ticking the box makes the dialog taller (Format and Frame time appear) and it re-centres, so the box is not where
# it was tapped. Count ticked (cyan) boxes in the boxes' column before and after: "Keep screen on" is ticked already.
cyan_boxes() {
    python3 -c "$PNG_LIB
w, h, bpp, A = load(sys.argv[1])
n = 0
for y in range(int(h * 0.15), int(h * 0.92)):
    for x in range(100, 146):
        i = (y * w + x) * bpp
        if A[i+2] > 170 and A[i] < 110 and A[i+1] > 120: n += 1
print(n)
" "$1" 2>/dev/null
}
T0=$(cyan_boxes "$(last_shot er_export_dialog)"); T1=$(cyan_boxes "$(last_shot er_export_ticked)")
echo "cyan pixels in the tick-box column: ${T0:-none} before the tap, ${T1:-none} after"
TICKED=0; [ -n "$T0" ] && [ -n "$T1" ] && [ "$T1" -ge $((T0 + 300)) ] && TICKED=1
result "the 'Export single frame' box is ticked (one more ticked box in the picture)" "$TICKED"
[ "$TICKED" = 1 ] || finish
GO=$(python3 -c "$PNG_LIB
w, h, bpp, A = load(sys.argv[1])
xs = []; ys = []
for y in range(int(h * 0.30), int(h * 0.97), 2):
    for x in range(0, w, 2):
        i = (y * w + x) * bpp
        r, g, b = A[i], A[i+1], A[i+2]
        if g > 225 and r < 195 and b < 205 and g - r > 50: xs.append(x); ys.append(y)     # the mint-to-lime button
if len(xs) < 400: print(''); sys.exit()
xs.sort(); ys.sort()
print(xs[len(xs) // 2], ys[len(ys) // 2])
" "$(last_shot er_export_ticked)" 2>/dev/null)
echo "'Export Now' by its colour: ${GO:-not found}"
[ -n "$GO" ] || { result "'Export Now' is found (by its colour)" 0; finish; }
tap $GO
DONE=0
# A one-frame export still renders the film up to that frame, and the emulator draws slowly (minutes for 6 s of
# film). Wait for its end: closing early only minimises a running export, which is a different way back.
# Up to about 25 min: a frame 40 s into a film took longer than the 120 rounds there were (run 49819138159).
for i in $(seq 1 360); do
    settle 3
    adb logcat -d | grep -q -E "ExportService.*Export (completed|failed|cancelled)" && { DONE=1; break; }
done
settle 3
shot er_export_done
adb logcat -d | grep -E "single-frame|Export (started|completed|failed)|ExportService" | tail -8
result "the one-frame export finished (log)" "$DONE"
adb logcat -d | grep -o "Pause rests on the picture: .*" | tail -2
adb logcat -d | grep -o "single-frame: T=[0-9]*ms" | tail -1
# The exported image, by the file name the export logged (its folder is blanked in the log).
IMG_NAME=$(adb logcat -d | grep -o "Single-frame export completed: .*" | tail -1 | grep -o "[A-Za-z0-9_.-]*\.png" | tail -1)
IMG_LOCAL="$OUT/zz_er_exported.png"; rm -f "$IMG_LOCAL"
if [ -n "$IMG_NAME" ]; then
    IMG_DEV=$(adb shell "find /sdcard/ -name '$IMG_NAME' 2>/dev/null | head -1" | tr -d '\r')
    if [ -n "$IMG_DEV" ]; then
        adb pull "$IMG_DEV" "$IMG_LOCAL" >/dev/null 2>&1
    else
        IMG_DEV=$(adb shell "run-as $PKG find . -name '$IMG_NAME' 2>/dev/null | head -1" | tr -d '\r')
        [ -n "$IMG_DEV" ] && adb exec-out run-as "$PKG" cat "$IMG_DEV" > "$IMG_LOCAL" 2>/dev/null
    fi
fi
echo "the exported image: ${IMG_NAME:-no name in the log} at ${IMG_DEV:-nowhere found}, $(wc -c < "$IMG_LOCAL" 2>/dev/null || echo 0) bytes fetched"

# back to the editor: the export screen's ARROW when the screen can be read, else the phone's Back (on the export
# screen Back closes a finished export back to the editor; it is not pressed when the editor is already in front).
# NOT the tick ("Done"): that saves and LEAVES the editor (run 49555846369 ended on the phone's home screen).
if fresh_dump; then
    if has "export_btn_back"; then tap_text "export_btn_back" >/dev/null 2>&1; echo "closed with the export screen's arrow"
    elif has "btn_play_pause"; then echo "the editor is already in front"
    else key KEYCODE_BACK; echo "closed with Back (unknown screen)"; fi
else
    key KEYCODE_BACK; echo "closed with Back (the screen could not be read)"
fi
fi
settle 8
shot er_back
fresh_dump && has "btn_play_pause" && ! has "export_btn_done"
result "the editor is in front again" "$([ $? = 0 ] && echo 1 || echo 0)"
C2=$(clock er_back)
echo "CLOCK back in the editor: $C2"
result "the clock reads the same before and after the export ($C1 / $C2)" "$([ -n "$C1" ] && [ "$C1" = "$C2" ] && echo 1 || echo 0)"

# ── the same frame? read the frame number each picture shows ────────────────────────────────────────────────────
FRAMES=$(python3 -c "$PNG_LIB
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
out = []
for p in sys.argv[1:5]:
    try: out.append(frame_no(load(p)))
    except Exception: out.append(-1)
print(*out)
" "$(last_shot er_open)" "$(last_shot er_paused)" "$(last_shot er_back)" "$IMG_LOCAL" 2>/dev/null)
echo "frame number: at opening, paused, after the export, in the exported image: ${FRAMES:-not read}"
set -- ${FRAMES:--1 -1 -1 -1}; F_OPEN=$1; F_PAUSED=$2; F_BACK=$3; F_IMG=${4:--1}
result "the frame number can be read off all three pictures ($F_OPEN, $F_PAUSED, $F_BACK)" \
    "$([ "$F_OPEN" -ge 0 ] && [ "$F_PAUSED" -ge 0 ] && [ "$F_BACK" -ge 0 ] && echo 1 || echo 0)"
result "the film was paused well away from its first frame (frame $F_PAUSED; it opened on frame $F_OPEN)" \
    "$([ "$F_PAUSED" -ge $((F_OPEN + 30)) ] && echo 1 || echo 0)"
# Where the PLAYHEAD was: the editor's own clock, as the player saved it when the export took it away. The line
# "Playback state: READY, pendingSeek=<ms>" is the reload after the export asking for that moment.
# Until 12-15 the paused PICTURE could not be the yardstick: on this emulator's slow decoder the picture on screen at
# a pause is the last frame it managed to draw, 13 to 17 frames behind the player's clock, and the playhead stood on
# the clock. Now the pause moves the player and the playhead onto the drawn frame, so the lag printed here is 0.
SEEK_MS=$(adb logcat -d | grep -o "Playback state: READY, pendingSeek=[0-9][0-9]*" | tail -1 | grep -o "[0-9]*$")
SEEK_MS=${SEEK_MS:--1}
F_HEAD=-1; [ "$SEEK_MS" -ge 0 ] && F_HEAD=$(( (SEEK_MS * 30 + 999) / 1000 ))   # the first frame at or after it
echo "the playhead when the export took the player: ${SEEK_MS} ms = frame $F_HEAD; the paused picture showed frame $F_PAUSED ($((F_HEAD - F_PAUSED)) behind)"
D_FR=$((F_BACK - F_HEAD)); [ "$D_FR" -lt 0 ] && D_FR=$((-D_FR))
# The pendingSeek is the seek's own unit (source ms across a loop's passes): read as a frame only for the plain film.
[ "$ER_LOOP_AFTER" -gt 0 ] && echo "INFO (looped clip: the playhead-frame check is the plain film's; the clock check above judges where it went back to)" || \
result "after the export the preview is on the playhead's frame, to within one frame (frame $F_BACK against $F_HEAD; it was the first frame before the fix)" \
    "$([ "$F_BACK" -ge 0 ] && [ "$F_HEAD" -ge 30 ] && [ "$D_FR" -le 1 ] && echo 1 || echo 0)"
# STU-8e: in a sped-up loop's later pass the playhead stands where the paused picture is: its place in its pass is the
# picture's film time over the speed. Before the fix it added the film time unscaled (2 s ahead at 2x, run 49791780694:
# 44066 ms against frame 122, whose place is 42033).
if [ "$ER_LOOP_AFTER" -gt 0 ]; then
    HEAD_OFF=$(awk -v tl="${TL_PAUSED:--1}" -v f="$F_PAUSED" -v sp="$ER_SPEED" -v out="$ER_OUT" 'BEGIN {
        if (tl < 0 || f < 0) { print -1; exit }
        rep = out / sp; local = (tl - rep) % rep; want = f * 1000 / 30 / sp; d = local - want
        if (d > rep / 2) d -= rep; if (d < -rep / 2) d += rep; if (d < 0) d = -d; printf "%d", d }')
    result "the playhead after the pause stands at the paused picture's place in its pass (${TL_PAUSED:-?} ms against frame $F_PAUSED: ${HEAD_OFF} ms off)" \
        "$([ "$HEAD_OFF" -ge 0 ] && [ "$HEAD_OFF" -le 50 ] && echo 1 || echo 0)"
fi
# STU-8c: the three pictures are one frame, to the frame.
result "after the export the preview shows the very frame the film was paused on (frame $F_BACK against $F_PAUSED; 17 frames on, before the fix)" \
    "$([ "$F_PAUSED" -ge 30 ] && [ "$F_BACK" = "$F_PAUSED" ] && echo 1 || echo 0)"
[ "${ER_MODE:-export}" = home ] && finish
result "the exported image can be read (frame $F_IMG)" "$([ "$F_IMG" -ge 0 ] && echo 1 || echo 0)"
result "the exported image is the frame that was on screen (frame $F_IMG against $F_PAUSED; 14 frames on, before the fix)" \
    "$([ "$F_PAUSED" -ge 30 ] && [ "$F_IMG" = "$F_PAUSED" ] && echo 1 || echo 0)"
finish
