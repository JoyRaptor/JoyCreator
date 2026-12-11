# W1-P086 / VL-i: a VisLab look's sprite pictures come back from the Joy Creator folder after a reinstall.
# The state a reinstall (or a new phone) leaves: the look file and its pictures folder are in the Joy Creator folder
# (Supplies/Looks/TEST Hop.vis.json + "TEST Hop pictures/TEST Hop sheet.png", as LookPictures.carry writes them), and
# the app's own copy of the sheet (files/vislab/sheets/...) is gone. Opening VisLab on that look must copy the picture
# back into the app (LookPictures.restore -> files/vislab/sheets/folder-*.png, the same bytes) and draw it: the look's
# only layer is the sprite, a solid green sheet on black, so green pixels on screen mean the picture came back.
# Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
LOOKS="$FOLDER/Supplies/Looks"
CHECKS=0; FAILS=0
check() { CHECKS=$((CHECKS+1)); if [ "$2" = 1 ]; then echo "CHECK $1: PASS"; else FAILS=$((FAILS+1)); echo "CHECK $1: FAIL ${3:-}"; fi; }

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2

if ! command -v ffmpeg >/dev/null 2>&1; then
    sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
fi
# a 4x1 sheet of solid green cells (256 px each)
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x22E040:size=1024x256" -frames:v 1 "/tmp/TEST Hop sheet.png"
ls -l "/tmp/TEST Hop sheet.png" || check "test sheet made" 0 "(no ffmpeg)"
SHA=$(sha256sum "/tmp/TEST Hop sheet.png" | cut -d' ' -f1)
APPDIR="/data/user/0/$PKG/files/vislab/sheets"
python3 - "$APPDIR" <<'PY'
import json, sys
sheet = {"spriteSchemaVersion": 1, "id": "test-hop-sheet", "name": "TEST Hop", "kind": "grid",
         # the app's own copy, which a reinstall wiped: it is not there
         "sheetUri": "file://" + sys.argv[1] + "/gone-3f2a9c.png",
         "folderSheet": "TEST Hop pictures/TEST Hop sheet.png",
         "cols": 4, "rows": 1, "fps": 8, "order": "rows", "marginX": 0, "marginY": 0, "spacingX": 0, "spacingY": 0,
         "pivotX": 0.5, "pivotY": 0.5, "frameUris": [], "cells": []}
look = {"format": "joy.vis/1", "id": "test-hop", "name": "TEST Hop", "family": "Game FX", "description": "TEST",
        "palette": ["#22E040"], "background": "#000000",
        "layers": [{"type": "sprite", "name": "Sprite", "add": 0, "sheet": sheet,
                    "p": {"play": 1, "size": 0.6, "pump": 0, "halo": 0, "palShift": 0}}],
        "post": {"p": {"bloom": 0, "vignette": 0, "grain": 0}}}
json.dump(look, open("/tmp/TEST Hop.vis.json", "w"))
PY
adb shell mkdir -p "'$LOOKS/TEST Hop pictures'"
adb push "/tmp/TEST Hop.vis.json" "$LOOKS/TEST Hop.vis.json" >/dev/null
adb push "/tmp/TEST Hop sheet.png" "$LOOKS/TEST Hop pictures/TEST Hop sheet.png" >/dev/null
adb shell "ls -la '$LOOKS' '$LOOKS/TEST Hop pictures'"
before=$(adb shell "run-as $PKG ls files/vislab/sheets 2>/dev/null" | tr -d '\r' | grep -c 'folder-')
echo "app sheet copies from the folder before: $before"
check "the app holds no copy of the picture before" "$([ "$before" -eq 0 ] && echo 1 || echo 0)"

adb logcat -c
# opened still (one frame, then paused): a playing look at 2 fps on the software GPU starved the emulator (run 48705548861)
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --es vislab_look test-hop --ez vislab_still true >/dev/null
back=""
for i in $(seq 1 40); do
    sleep 3
    back=$(adb shell "run-as $PKG ls files/vislab/sheets 2>/dev/null" | tr -d '\r' | grep 'folder-' | head -1)
    [ -n "$back" ] && break
done
echo "waited $((i * 3)) s for the picture"
settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
# the room picks the asked-for look only once every look is read; on a first run that is after it writes its built-in
# looks into the folder (about 25 s on the emulator, run 48707317225)
on=0
for i in $(seq 1 20); do
    dump look_room
    if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "TEST Hop" | grep -qv '^0$'; then on=1; break; fi
    sleep 5
done
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -12
check "VisLab shows the TEST Hop look" "$on"
settle 3
adb exec-out screencap -p > "$OUT/look_pictures.png"
echo "brought back: '$back'"
check "the picture is copied back into the app" "$([ -n "$back" ] && echo 1 || echo 0)"
if [ -n "$back" ]; then
    got=$(adb exec-out "run-as $PKG cat files/vislab/sheets/$back" | sha256sum | cut -d' ' -f1)
    check "the copy is the folder's picture, byte for byte" "$([ "$got" = "$SHA" ] && echo 1 || echo 0)" "($got vs $SHA)"
fi

python3 - "$OUT/look_pictures.png" <<'PY' | tee /tmp/green.txt
import sys, zlib, struct
data = open(sys.argv[1], "rb").read()
pos, w, h, ctype, idat = 8, 0, 0, 0, b""
while pos < len(data):
    ln, = struct.unpack(">I", data[pos:pos + 4]); typ = data[pos + 4:pos + 8]; body = data[pos + 8:pos + 8 + ln]; pos += 12 + ln
    if typ == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", body[:10])
    elif typ == b"IDAT": idat += body
raw = zlib.decompress(idat); bpp = 4 if ctype == 6 else 3; stride = w * bpp
prev = bytearray(stride); i = 0; green = 0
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
    prev = line
    for x in range(0, w, 3):
        r, g, bl = line[x * bpp], line[x * bpp + 1], line[x * bpp + 2]
        if g > 170 and r < 110 and bl < 130: green += 1
print("green pixels (every 3rd column): %d" % green)
PY
G=$(grep -o '[0-9]*$' /tmp/green.txt)
check "the look draws its sprite (green on screen)" "$([ "${G:-0}" -gt 3000 ] && echo 1 || echo 0)" "(${G:-0}; look_pictures_room.png)"
adb logcat -d | grep -iE "VisLab|LookPictures|Skipped|not a readable" | grep -iE "look|sheet|picture" | tail -8
crash=$(adb logcat -d | grep -cE "FATAL EXCEPTION")
check "no crash" "$([ "$crash" -eq 0 ] && echo 1 || echo 0)"

adb shell am force-stop "$PKG"
adb shell rm -rf "'$LOOKS/TEST Hop pictures'" "'$LOOKS/TEST Hop.vis.json'"
echo "LOOK_PICTURES: $((CHECKS-FAILS)) passed, $FAILS failed"
echo "script done"
