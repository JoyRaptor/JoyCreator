# STU-8f: CUT A PICTURE-IN-PICTURE, on the emulator (sourced by run.sh).
# A project with a black main video and a 40 s colour-bar picture-in-picture. The film plays some seconds and is
# paused (any playhead well inside the PiP will do; the first run stopped near 12 s), the PiP is selected, Split is
# pressed, and the SAVED project is read back: there must be two pieces that meet at the cut and together are as long
# as the PiP was. Until 12-15 the right piece was one millisecond long and everything after the playhead was gone.
# Then Undo: one PiP again, whole.
# The verdict comes from the project file, not from the screen; every step leaves a picture.
# Prints RESULT lines and "STU8_PIP_CUT: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_PIP_CUT: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }

PID_PC=emu-pip-cut-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_PC

# ── media: a black 720x1280 main video and a bright 640x360 test pattern for the PiP (as pip_pins.sh) ──────────
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the two videos)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i color=c=black:s=720x1280:r=30:d=40 -c:v libx264 -pix_fmt yuv420p /tmp/pc_main.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i smptebars=size=640x360:rate=30:duration=40 -c:v libx264 -pix_fmt yuv420p /tmp/pc_pip.mp4 \
  || { result "make the two videos" 0; finish; }
adb push /tmp/pc_main.mp4 /data/local/tmp/pc_main.mp4 >/dev/null
adb push /tmp/pc_pip.mp4 /data/local/tmp/pc_pip.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/pc_main.mp4 /data/local/tmp/pc_pip.mp4

python3 - /tmp/pc_project.json <<'PY'
import json, sys
def clip(cid, uri):
    return {"id": cid, "sourceUri": uri, "inPointMs": 0, "outPointMs": 40000, "sourceDurationMs": 40000,
            "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0}
main = clip("pc-main-0000-4000-8000-000000000001", "project://main.mp4")
pip = clip("pc-pip-0000-4000-8000-000000000002", "project://pip.mp4")
key = lambda v: [{"t": 0, "v": v, "e": "LINEAR"}]
pip.update({"layerId": "video", "overlayStartMs": 0,
            "overlayTransform": {"x": key(0.5), "y": key(0.45), "scale": key(0.7), "rotation": key(0.0)}})
d = {"schemaVersion": 7, "id": "emu-pip-cut-0001", "name": "Cut a PiP", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [main], "overlayClips": [pip], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/pc_project.json /data/local/tmp/pc_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/pc_project.json $P/project.json && run-as $PKG cp /data/local/tmp/pc_main.mp4 $P/main.mp4 && run-as $PKG cp /data/local/tmp/pc_pip.mp4 $P/pip.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_PC" >/dev/null
settle 12
dump; if has "Got it"; then tap_text "Got it" >/dev/null; settle 2; fi
shot cut_open

# pips <label>: read the saved project back and print its picture-in-pictures as "start in out" lines, in start order
pips() {
    adb shell "run-as $PKG cat $P/project.json" > "/tmp/pc_$1.json" 2>/dev/null
    python3 - "/tmp/pc_$1.json" <<'PY'
import json, sys
try:
    d = json.load(open(sys.argv[1]))
except Exception as e:
    print("unreadable", e); sys.exit()
rows = sorted((c.get("overlayStartMs", 0), c.get("inPointMs", 0), c.get("outPointMs", 0))
              for c in d.get("timeline", {}).get("overlayClips", []))
for r in rows:
    print(*r)
PY
}

BEFORE=$(pips before)
echo "PiPs before: $(echo "$BEFORE" | tr '\n' ';')"
result "the project opens with one 40 s picture-in-picture" "$([ "$BEFORE" = "0 0 40000" ] && echo 1 || echo 0)"
[ "$BEFORE" = "0 0 40000" ] || finish

# ── where the PiP is: the bright test pattern in the preview ──────────────────────────────────────────────────
last_shot() { ls "$OUT"/*_"$1".png 2>/dev/null | tail -1; }
BOX=$(python3 - "$(last_shot cut_open)" <<'PY'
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
try:
    w, h, bpp, A = load(sys.argv[1])
except Exception:
    print(''); sys.exit()
xs = []; ys = []
for y in range(150, int(h * 0.60), 4):          # the preview only, well above the timeline
    for x in range(0, w, 4):
        i = (y * w + x) * bpp
        if max(A[i], A[i+1], A[i+2]) > 70 and (max(A[i], A[i+1], A[i+2]) - min(A[i], A[i+1], A[i+2])) > 40:
            xs.append(x); ys.append(y)
if len(xs) < 200: print(''); sys.exit()
xs.sort(); ys.sort(); k = len(xs) // 50
print((xs[k] + xs[-1 - k]) // 2, (ys[k] + ys[-1 - k]) // 2)
PY
)
echo "PiP centre on screen: ${BOX:-not found}"
[ -n "$BOX" ] || { result "the PiP is on screen (bright test pattern over black)" 0; finish; }
result "the PiP is on screen (bright test pattern over black)" 1
set -- $BOX; CX=$1; CY=$2

# ── move the playhead into the PiP: play a few seconds, pause ─────────────────────────────────────────────────
tap_text "btn_play_pause" >/dev/null 2>&1 || { shot cut_no_play_button; result "the play button is found" 0; finish; }
settle 4
tap_text "btn_play_pause" >/dev/null 2>&1
settle 3
shot cut_paused
# ── select the PiP: one tap on the test pattern in the preview, while paused ──────────────────────────────────
tap "$CX" "$CY"; settle 3
shot cut_selected

# ── cut ───────────────────────────────────────────────────────────────────────────────────────────────────────
if ! tap_text "tool_split" >/dev/null 2>&1; then
    tap_text "=Split" >/dev/null 2>&1 || { shot cut_no_split_tool; dump cut_no_split_tool; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60; result "the Split tool is found" 0; finish; }
fi
settle 6          # the project saves itself shortly after an edit
shot cut_done
AFTER=$(pips after)
echo "PiPs after the cut: $(echo "$AFTER" | tr '\n' ';')"
N=$(echo "$AFTER" | grep -c .)
result "the cut leaves two picture-in-pictures (it left one whole one: the cut did not reach the PiP; or see the lines above)" "$([ "$N" = 2 ] && echo 1 || echo 0)"
if [ "$N" = 2 ]; then
    set -- $(echo "$AFTER" | tr '\n' ' '); LS=$1; LI=$2; LO=$3; RS=$4; RI=$5; RO=$6
    LLEN=$((LO - LI)); RLEN=$((RO - RI))
    echo "left: start $LS, $LLEN ms of film from $LI   right: start $RS, $RLEN ms of film from $RI"
    result "the left piece keeps its start and the film's first moment" "$([ "$LS" = 0 ] && [ "$LI" = 0 ] && echo 1 || echo 0)"
    result "the cut is well inside the PiP (2 s to 38 s), so the next lines mean something" "$([ "$LO" -ge 2000 ] && [ "$LO" -le 38000 ] && echo 1 || echo 0)"
    result "the right piece is everything after the cut (it was 1 ms long before the fix)" "$([ "$RLEN" = "$((40000 - LO))" ] && [ "$RLEN" -ge 2000 ] && echo 1 || echo 0)"
    result "the right piece starts where the left one ends, in time and in the film" "$([ "$RS" = "$((LS + LLEN))" ] && [ "$RI" = "$LO" ] && echo 1 || echo 0)"
    result "the right piece runs to the film's end; together they are the 40 s the PiP was" "$([ "$RO" = 40000 ] && [ "$((LLEN + RLEN))" = 40000 ] && echo 1 || echo 0)"
fi

# ── one Undo puts the whole PiP back ──────────────────────────────────────────────────────────────────────────
if [ "$N" = 2 ]; then
    tap_text "btn_undo" >/dev/null 2>&1 || { shot cut_no_undo; result "the Undo button is found" 0; finish; }
    settle 6
    shot cut_undone
    UNDONE=$(pips undone)
    echo "PiPs after Undo: $(echo "$UNDONE" | tr '\n' ';')"
    result "one Undo: one whole 40 s picture-in-picture again" "$([ "$UNDONE" = "0 0 40000" ] && echo 1 || echo 0)"
fi
finish
