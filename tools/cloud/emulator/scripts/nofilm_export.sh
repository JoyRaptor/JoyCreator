# DR4-d: a picture-only project (two photos, no film, canvas "original") exports in the shape its preview shows.
# The preview takes the first photo's shape (FaditorEditorActivity.resolveCanvasAspect); the export now does too
# (ExportManager.inferSourceDims -> NoFilmCanvas.fitPicture). Before 12-09 the export letterboxed every picture into
# 1080x1920. The first photo is solid orange 1600x1000 (landscape), the second solid teal 900x1600 (portrait), so:
#   export: ffprobe says 1600x1000;  preview: the orange area on screen measures 1.6 wide to 1 high.
# Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
PID=TEST-dr4d-nofilm

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"

if ! command -v ffmpeg >/dev/null 2>&1; then
    sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
fi
command -v ffmpeg >/dev/null 2>&1 || echo "CHECK ffmpeg on the runner: FAIL (no test photos can be made)"
ffmpeg -loglevel error -y -f lavfi -i "color=c=0xFF8C1A:size=1600x1000" -frames:v 1 /tmp/TEST_dr4d_a.png
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x14B8A6:size=900x1600" -frames:v 1 /tmp/TEST_dr4d_b.png
python3 - "$PID" <<'PY'
import json, sys
pid = sys.argv[1]
def pic(n, name):
    return {"id": "%s-%d" % (pid, n), "sourceUri": "project://" + name, "imageClip": True, "inPointMs": 0, "outPointMs": 2000,
            "sourceDurationMs": 2000, "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
            "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0,
            "loopBeforeMs": 0, "loopAfterMs": 0}
tl = {"clips": [pic(1, "TEST_dr4d_a.png"), pic(2, "TEST_dr4d_b.png")], "rippleMode": "ripple", "textOverlays": []}
p = {"schemaVersion": 7, "id": pid, "name": "TEST dr4d picture only", "createdAt": 1796689329454,
     "lastModified": 1796689706543, "timeline": tl, "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(p, open("/tmp/%s.json" % pid, "w"))
PY
for f in "$PID.json" TEST_dr4d_a.png TEST_dr4d_b.png; do adb push "/tmp/$f" "/data/local/tmp/$f" >/dev/null; done
adb shell chmod 644 /data/local/tmp/TEST_dr4d_a.png /data/local/tmp/TEST_dr4d_b.png "/data/local/tmp/$PID.json"
D="files/faditor/projects/$PID"
adb shell "run-as $PKG mkdir -p $D && run-as $PKG cp /data/local/tmp/$PID.json $D/project.json && run-as $PKG cp /data/local/tmp/TEST_dr4d_a.png $D/TEST_dr4d_a.png && run-as $PKG cp /data/local/tmp/TEST_dr4d_b.png $D/TEST_dr4d_b.png"
adb shell "run-as $PKG ls -l $D"

# 1. the preview: open the project, measure the orange area on screen
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
settle 3
adb exec-out screencap -p > "$OUT/preview.png"
shot preview_look
python3 - "$OUT/preview.png" <<'PY' | tee /tmp/preview_shape.txt
import sys, zlib, struct
# a tiny PNG reader (no Pillow on the runner): 8-bit RGB/RGBA, non-interlaced, as screencap writes
data = open(sys.argv[1], "rb").read()
pos, chunks = 8, []
w = h = ctype = 0
idat = b""
while pos < len(data):
    ln, = struct.unpack(">I", data[pos:pos + 4]); typ = data[pos + 4:pos + 8]; body = data[pos + 8:pos + 8 + ln]; pos += 12 + ln
    if typ == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", body[:10])
    elif typ == b"IDAT": idat += body
raw = zlib.decompress(idat)
bpp = 4 if ctype == 6 else 3
stride = w * bpp
rows, prev = [], bytearray(stride)
i = 0
for y in range(h):
    f = raw[i]; line = bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
    for x in range(stride):
        a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
        if f == 1: line[x] = (line[x] + a) & 255
        elif f == 2: line[x] = (line[x] + b) & 255
        elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
        elif f == 4:
            p = a + b - c; pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
            line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    rows.append(line); prev = line
x0, y0, x1, y1 = w, h, -1, -1
for y in range(0, int(h * 0.6)):
    line = rows[y]
    for x in range(0, w, 2):
        r, g, b = line[x * bpp], line[x * bpp + 1], line[x * bpp + 2]
        if r > 200 and 100 < g < 190 and b < 80:
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
if x1 < 0:
    print("orange area: none found"); sys.exit(0)
aw, ah = x1 - x0 + 2, y1 - y0 + 1
print("orange area: %dx%d at %d,%d aspect %.3f" % (aw, ah, x0, y0, aw / ah))
PY
A=$(grep -o 'aspect [0-9.]*' /tmp/preview_shape.txt | cut -d' ' -f2)
if [ -n "$A" ] && python3 -c "import sys; sys.exit(0 if abs($A - 1.6) < 0.06 else 1)"; then
    add_result "CHECK the preview shows the first photo's shape (1.6): PASS ($A)"
else
    add_result "CHECK the preview shows the first photo's shape (1.6): FAIL (${A:-none}; preview_look.png)"
fi
key 4; settle 2
adb shell am force-stop "$PKG"; settle 2

# 2. the export
adb logcat -c
adb shell am start -n "$EXPORT_DEBUG" -e project_id "$PID" --ez keep_awake true >/dev/null
end=""
for i in $(seq 1 150); do
    sleep 4
    adb logcat -d -v epoch -s ExportService:* > /tmp/exp.txt
    end=$(grep -m1 -E "Export completed|Export failed|Export cancelled" /tmp/exp.txt)
    [ -n "$end" ] && break
done
adb logcat -d -v epoch > "$OUT/export_logcat.txt"
echo "export end: $end"
grep -E "ExportManager|ExportService" "$OUT/export_logcat.txt" | grep -iE "canvas|dims|resolution|[0-9]+x[0-9]+" | tail -12
NAME=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/export_logcat.txt" | sed -E 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
if [ -n "$NAME" ] && adb pull "$FOLDER/$NAME" "$OUT/export.mp4" >/dev/null 2>&1; then
    WH=$(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=s=x:p=0 "$OUT/export.mp4")
    ROT=$(ffprobe -v error -select_streams v:0 -show_entries stream_side_data=rotation -of csv=p=0 "$OUT/export.mp4" | head -1)
    echo "exported $NAME: $WH rotation '${ROT}'"
    if [ "$WH" = "1600x1000" ]; then add_result "CHECK the export is the first photo's shape (1600x1000): PASS"
    else add_result "CHECK the export is the first photo's shape (1600x1000): FAIL ($WH)"; fi
    if [ -n "$A" ] && [ -n "$WH" ]; then
        python3 -c "w,h=map(int,'$WH'.split('x')); import sys; sys.exit(0 if abs(w/h-$A)<0.06 else 1)" \
            && add_result "CHECK export and preview have the same shape: PASS" \
            || add_result "CHECK export and preview have the same shape: FAIL (export $WH, preview $A)"
    fi
    adb shell rm -f "'$FOLDER/$NAME'"
else
    add_result "CHECK the export is the first photo's shape (1600x1000): FAIL (no export file; $end)"
fi

adb shell "run-as $PKG rm -rf files/faditor/projects/$PID files/hero/exports/$PID.txt"
adb shell rm -f "/data/local/tmp/$PID.json" /data/local/tmp/TEST_dr4d_a.png /data/local/tmp/TEST_dr4d_b.png
cat "$RESULT"
echo "script done"
