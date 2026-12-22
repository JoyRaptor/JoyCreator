# P010 stage 2: PINS ON A VIDEO PiP. A project with a black main video and a bright, STILL colour-bar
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
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }   # a stale package list fails the first try
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the two videos)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i color=c=black:s=720x1280:r=30:d=12 -c:v libx264 -pix_fmt yuv420p /tmp/main.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i smptebars=size=640x360:rate=30:duration=12 -c:v libx264 -pix_fmt yuv420p /tmp/pip.mp4 \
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
            "overlayTransform": {"x": key(0.5), "y": key(0.80), "scale": key(0.7), "rotation": key(0.0)}})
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
# the preview only: the timeline below it has a bright green PiP bar that would stretch the box
for y in range(150, int(h * 0.70), 4):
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
# The PiP's item on the timeline: the green bar on the overlay track, above the main clip.
TL=$(python3 -c "$PNG_LIB
w, h, bpp, A = load(sys.argv[1])
xs = []; ys = []
for y in range(int(h * 0.83), int(h * 0.87), 3):   # the overlay track row only (not the overview bar above, nor the main clip below)
    for x in range(0, w, 3):
        i = (y * w + x) * bpp
        r, g, b = A[i], A[i+1], A[i+2]
        if max(r, g, b) > 120 and max(r, g, b) - min(r, g, b) > 70:   # a coloured bar or its picture strip
            xs.append(x); ys.append(y)
if len(xs) < 100: print(''); sys.exit()
xs.sort(); ys.sort()
print(xs[len(xs) * 3 // 5], ys[len(ys) // 2])
" "$(last_shot pip_open)")
[ -n "$TL" ] || TL="800 1893"
set -- $TL; TX=$1; TY=$2
echo "PiP timeline item at $TX,$TY"

# drawer_open: the PiP's drawer is up when its tab row (labelled pills) is in the dump
drawer_open() { dump; has "=Puppet" || has "=Mask" || has "=Blend"; }
on_puppet() { dump; has "Pin tool"; }
opened=0
# 1. long-press the timeline item (opens the PiP's drawer); 2. double-tap the PiP in the preview;
# 3. tap the timeline item to select it, then double-tap it.
hold "$TX" "$TY" 1100; settle 3
if drawer_open; then opened=1; echo "drawer opened by holding the timeline item"; fi
if [ "$opened" = 0 ]; then
    adb shell "input tap $CX $CY; input tap $CX $CY"; settle 3
    if drawer_open; then opened=1; echo "drawer opened by double-tapping the PiP"; fi
fi
if [ "$opened" = 0 ]; then
    tap "$TX" "$TY"; settle 2
    adb shell "input tap $TX $TY; input tap $TX $TY"; settle 3
    if drawer_open; then opened=1; echo "drawer opened by double-tapping the timeline item"; fi
fi
dump pip_drawer
shot pip_drawer
result "the video PiP's drawer opens" "$opened"
[ "$opened" = 1 ] || finish

# the Puppet tab: a labelled pill, the last one; scroll the tab row left until it shows
on=0
for i in 1 2 3 4; do
    if tap_text "=Puppet" >/dev/null 2>&1; then settle 2; on_puppet && { on=1; break; }; fi
    # The tab pills sit in their own scrolling row, between the name and the header toggles
    # (Mute/Hide/Lock...). Swipe INSIDE that row only: a swipe that starts on a toggle taps it.
    ROW=$(python3 - /tmp/ui.xml <<'PY'
import re, sys
s = open(sys.argv[1], encoding="utf-8", errors="replace").read()
B = r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'
tab = None
for d in ("Mask", "Green screen", "Effects", "Blend mode", "Transform", "Lanes"):
    m = re.search(r'content-desc="%s"[^>]*%s' % (re.escape(d), B), s)
    if m: tab = [int(v) for v in m.groups()]; break
if tab is None: sys.exit()
cy = (tab[1] + tab[3]) // 2
for m in re.finditer(r'class="android.widget.HorizontalScrollView"[^>]*%s' % B, s):
    x0, y0, x1, y1 = [int(v) for v in m.groups()]
    if x0 <= tab[0] and tab[2] <= x1 and y0 <= cy <= y1 and x1 - x0 > 60:
        print(x1 - 12, x0 + 12, cy); break
PY
)
    [ -n "$ROW" ] || { echo "tab row not found"; break; }
    set -- $ROW
    echo "scrolling the tab row: $1 -> $2 at y=$3"
    swipe "$1" "$3" "$2" "$3" 500; settle 1
    dump
done
shot puppet_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
result "the video PiP's drawer has the Puppet tab with the pin tools" "$on"
[ "$on" = 1 ] || finish

# ── place three pins on the video ────────────────────────────────────────────────────────────
# The Puppet drawer grows once a pin is selected (its settings), down over the PiP; a tap on its
# bottom grip closes it. Before every tap on the picture, drag that grip up out of the PiP's way.
shrink_drawer() {
    dump
    local g
    g=$(python3 - /tmp/ui.xml "$Y0" <<'PY'
import re, sys
s = open(sys.argv[1], encoding="utf-8", errors="replace").read(); top = int(sys.argv[2])
m = re.search(r'content-desc="Drag to resize, tap to close"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s)
if m:
    x0, y0, x1, y1 = map(int, m.groups())
    if y1 > top - 20: print((x0 + x1) // 2, (y0 + y1) // 2)
PY
)
    [ -n "$g" ] || return 0
    set -- $g
    echo "drawer grip at $1,$2 is over the PiP: dragging it up"
    swipe "$1" "$2" "$1" $((Y0 - 40)) 900; settle 2   # just clear of the PiP: a long fling up closes it
}
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1
tap_text "Pin tool" >/dev/null 2>&1; settle 1
for p in "$LX $PY_" "$RX $PY_" "$MX $MY"; do
    shrink_drawer
    set -- $p; tap "$1" "$2"; settle 2
done
shrink_drawer
shot pins
dump pins
adb logcat -d | grep -i "Puppet: mesh rebuilt\|Puppet: no mesh" | tail -5 | tee /tmp/pp_log.txt
built=0; grep -q "mesh rebuilt — 3 pins" /tmp/pp_log.txt && built=1
result "three pins build a mesh on the video (log: Puppet: mesh rebuilt — 3 pins)" "$built"
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1

# ── drag the bottom pin: the frame must bend (and the Puppet drawer must still be up) ─────────
tap_text "Grab tool" >/dev/null 2>&1; settle 1
shrink_drawer
DX=90; DY=110
swipe "$MX" "$MY" $((MX + DX)) $((MY + DY)) 1500; settle 3
shot bent
dump bent
still=0; has "Grab tool" && still=1
result "the Puppet drawer is still open after the drag (a drag that moved the whole PiP would not count)" "$still"
tap_text "=Undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1; settle 3
shot undone
dump undone
# The see-through drawer grows after a drag (key and take rows) and darkens what it covers: compare
# only the rows below its grip in every shot, so the drawer's own size never counts as a change.
YMIN=$(python3 - "$OUT/ui_pins.xml" "$OUT/ui_bent.xml" "$OUT/ui_undone.xml" <<'PY'
import re, sys
low = 0
for p in sys.argv[1:]:
    try: s = open(p, encoding="utf-8", errors="replace").read()
    except OSError: continue
    m = re.search(r'content-desc="Drag to resize, tap to close"[^>]*bounds="\[\d+,\d+\]\[\d+,(\d+)\]"', s)
    if m: low = max(low, int(m.group(1)))
print(low + 12)
PY
)
echo "comparing rows below y=$YMIN (under the drawer)"

# changed pixels inside the PiP, away from both ends of the dragged pin's marker
python3 -c "$PNG_LIB
_, _, _, P = load(sys.argv[1]); w, h, bpp, B = load(sys.argv[2]); _, _, _, U = load(sys.argv[3])
x0, y0, x1, y1, rx, ry, dx, dy, ymin = map(int, sys.argv[4:13])
def far(x, y):
    for (px, py) in ((rx, ry), (rx + dx, ry + dy)):
        if (x - px) ** 2 + (y - py) ** 2 < 90 * 90: return False
    return True
bent = undo = n = 0
for y in range(max(0, y0 - 80, ymin), min(h, y1 + 80), 2):
    for x in range(max(0, x0 - 80), min(w, x1 + 80), 2):
        if not far(x, y): continue
        i = (y * w + x) * bpp; n += 1
        if max(abs(P[i+k] - B[i+k]) for k in range(3)) > 60: bent += 1
        if max(abs(P[i+k] - U[i+k]) for k in range(3)) > 60: undo += 1
print('sampled %d; bent changed %d; after undo changed %d' % (n, bent, undo))
" "$(last_shot pins)" "$(last_shot bent)" "$(last_shot undone)" "$X0" "$Y0" "$X1" "$Y1" "$MX" "$MY" "$DX" "$DY" "$YMIN" | tee /tmp/pp_px.txt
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
