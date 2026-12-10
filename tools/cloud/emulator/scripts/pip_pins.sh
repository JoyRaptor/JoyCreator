# P010 stage 2: PINS ON A VIDEO PiP. A project with a black main video and a bright test-pattern
# picture-in-picture video; the PiP's drawer gets the picture's Puppet tab: place three pins on the
# video, drag one with Grab, and the frame must bend under it; one Undo must put the drag back.
# Same flow as puppet_donut.sh (which pins a picture), but on a video clip.
# Evidence: shots pip_open / pins / bent / undone, the "mesh rebuilt" log line, pixel tests.
# Prints RESULT lines and "PIP_PINS: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "PIP_PINS: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }

PID_PP=emu-pip-pins-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"

# ── media: a black 720x1280 main video and a bright 640x360 test pattern for the PiP ─────────
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1   # the runner has none by default (as marks_moments.sh)
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the two videos)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i color=c=black:s=720x1280:r=30:d=12 -c:v libx264 -pix_fmt yuv420p /tmp/main.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=640x360:rate=30:duration=12 -c:v libx264 -pix_fmt yuv420p /tmp/pip.mp4 \
  || { result "make the two videos" 0; finish; }
adb push /tmp/main.mp4 /data/local/tmp/pp_main.mp4 >/dev/null
adb push /tmp/pip.mp4 /data/local/tmp/pp_pip.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/pp_main.mp4 /data/local/tmp/pp_pip.mp4

python3 - /tmp/pp_project.json <<'PY'
import json, sys
def clip(cid, uri):
    return {"id": cid, "sourceUri": uri, "inPointMs": 0, "outPointMs": 12000, "sourceDurationMs": 12000,
            "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0}
main = clip("pp-main-0000-4000-8000-000000000001", "project://main.mp4")
pip = clip("pp-pip-0000-4000-8000-000000000002", "project://pip.mp4")
key = lambda v: [{"t": 0, "v": v, "e": "LINEAR"}]
pip.update({"layerId": "video", "overlayStartMs": 0,
            "overlayTransform": {"x": key(0.5), "y": key(0.62), "scale": key(0.9), "rotation": key(0.0)}})
d = {"schemaVersion": 7, "id": "emu-pip-pins-0001", "name": "Pins on video", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [main], "overlayClips": [pip], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/pp_project.json /data/local/tmp/pp_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
P=files/faditor/projects/$PID_PP
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/pp_project.json $P/project.json && run-as $PKG cp /data/local/tmp/pp_main.mp4 $P/main.mp4 && run-as $PKG cp /data/local/tmp/pp_pip.mp4 $P/pip.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_PP" >/dev/null
settle 12
dump; if has "Got it"; then tap_text "Got it" >/dev/null; settle 2; fi
shot pip_open

# ── where the PiP is: the bright pixels over the black main video ────────────────────────────
PNG_LIB=$(cat <<'PY'
import sys, zlib, struct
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
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
BOX=$(python3 -c "$PNG_LIB
w, h, bpp, A = load(sys.argv[1])
xs = []; ys = []
for y in range(300, min(h, 1900), 4):
    for x in range(0, w, 4):
        i = (y * w + x) * bpp
        if max(A[i], A[i+1], A[i+2]) > 70 and (max(A[i], A[i+1], A[i+2]) - min(A[i], A[i+1], A[i+2])) > 40:
            xs.append(x); ys.append(y)
if len(xs) < 200: print(''); sys.exit()
xs.sort(); ys.sort(); k = len(xs) // 50
print(xs[k], ys[k], xs[-1 - k], ys[-1 - k])
" "$(last_shot pip_open)")
echo "PiP box on screen: ${BOX:-not found}"
[ -n "$BOX" ] || { result "the PiP is on screen (bright test pattern over black)" 0; finish; }
result "the PiP is on screen (bright test pattern over black)" 1
set -- $BOX; X0=$1; Y0=$2; X1=$3; Y1=$4
W=$((X1 - X0)); H=$((Y1 - Y0)); CX=$(((X0 + X1) / 2)); CY=$(((Y0 + Y1) / 2))
# pins in the PiP's lower half (the drawer comes down over the top of the preview)
PY_=$((Y0 + H * 65 / 100))
LX=$((X0 + W * 18 / 100)); MX=$CX; RX=$((X0 + W * 80 / 100))
MY=$((Y0 + H * 85 / 100))

# ── the PiP's drawer, Puppet tab ─────────────────────────────────────────────────────────────
hold "$CX" "$CY" 1100; settle 3
dump pip_held
on=0
if tap_text "=Puppet" >/dev/null 2>&1; then settle 2; dump; has "Pin tool" && on=1; fi
if [ "$on" = 0 ]; then
    # the tab strip is drawn (no text node): the person icon is the LAST tab; try along the strip
    for x in 718 1000 940 880 820 760 660 600; do
        tap "$x" 39; settle 2; dump
        if has "Pin tool"; then on=1; echo "Puppet tab at x=$x"; break; fi
    done
fi
if [ "$on" = 0 ]; then
    # maybe the hold only selected it: double-tap opens the full drawer
    adb shell "input tap $CX $CY; input tap $CX $CY"; settle 3
    for x in 718 1000 940 880 820 760 660 600; do
        tap "$x" 39; settle 2; dump
        if has "Pin tool"; then on=1; echo "Puppet tab at x=$x (after double tap)"; break; fi
    done
fi
shot puppet_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
result "the video PiP's drawer has the Puppet tab with the pin tools" "$on"
[ "$on" = 1 ] || finish

# ── place three pins on the video ────────────────────────────────────────────────────────────
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1
tap_text "Pin tool" >/dev/null 2>&1; settle 1
tap "$LX" "$PY_"; settle 2
tap "$RX" "$PY_"; settle 2
tap "$MX" "$MY"; settle 2
shot pins
adb logcat -d | grep -i "Puppet: mesh rebuilt\|Puppet: no mesh" | tail -5 | tee /tmp/pp_log.txt
built=0; grep -q "mesh rebuilt — 3 pins" /tmp/pp_log.txt && built=1
grep -q "mesh rebuilt" /tmp/pp_log.txt && [ "$built" = 0 ] && built=1
result "the pins build a mesh on the video (log: Puppet: mesh rebuilt)" "$built"
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1

# ── drag the right pin: the frame must bend ──────────────────────────────────────────────────
tap_text "Grab tool" >/dev/null 2>&1; settle 1
DX=70; DY=-110
swipe "$RX" "$PY_" $((RX + DX)) $((PY_ + DY)) 1500; settle 3
shot bent
tap_text "=Undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1; settle 3
shot undone

# changed pixels inside the PiP, away from both ends of the dragged pin's marker
python3 -c "$PNG_LIB
_, _, _, P = load(sys.argv[1]); w, h, bpp, B = load(sys.argv[2]); _, _, _, U = load(sys.argv[3])
x0, y0, x1, y1, rx, ry, dx, dy = map(int, sys.argv[4:12])
def far(x, y):
    for (px, py) in ((rx, ry), (rx + dx, ry + dy)):
        if (x - px) ** 2 + (y - py) ** 2 < 130 * 130: return False
    return True
bent = undo = n = 0
for y in range(max(0, y0 - 80), min(h, y1 + 80), 2):
    for x in range(max(0, x0 - 80), min(w, x1 + 80), 2):
        if not far(x, y): continue
        i = (y * w + x) * bpp; n += 1
        if max(abs(P[i+k] - B[i+k]) for k in range(3)) > 60: bent += 1
        if max(abs(P[i+k] - U[i+k]) for k in range(3)) > 60: undo += 1
print('sampled %d; bent changed %d; after undo changed %d' % (n, bent, undo))
" "$(last_shot pins)" "$(last_shot bent)" "$(last_shot undone)" "$X0" "$Y0" "$X1" "$Y1" "$RX" "$PY_" "$DX" "$DY" | tee /tmp/pp_px.txt
BENT=$(grep -o "bent changed [0-9]*" /tmp/pp_px.txt | grep -o "[0-9]*$")
UNDO=$(grep -o "undo changed [0-9]*" /tmp/pp_px.txt | grep -o "[0-9]*$")
if [ -n "$BENT" ] && [ -n "$UNDO" ]; then
    result "dragging a pin bends the video beyond the pin marker ($BENT sampled pixels changed)" "$([ "$BENT" -gt 400 ] && echo 1 || echo 0)"
    result "one Undo puts the whole drag back ($UNDO changed after undo vs $BENT bent)" "$([ "$UNDO" -lt $((BENT / 5 + 50)) ] && echo 1 || echo 0)"
else
    result "pixel tests could not run" 0
fi
echo "LOOK pins.png (three pins on the test pattern), bent.png (the frame bent toward the dragged pin), undone.png"
finish
