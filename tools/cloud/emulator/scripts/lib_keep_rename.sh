# LIB-m1 / LIB-m2 / LIB-m3 (owner 12-17): keep a video's sound or one frame, and rename a file without breaking what
# uses it. A real Joy Creator folder holds "Clips/Beach day.mp4" (640x360, 6 s, AAC sound); a Studio project links it
# by its folder link, the way a big video or a brought-in file is linked.
#   S. The Library's long-press sheet saves the sound beside the video: "Beach day - sound.m4a" (the AAC copied as it
#      is, no second encode) and "Beach day - sound.mp3" (libmp3lame), both real sound files of the video's length.
#   F. Joybot in the player saves the exact frame, full size (640x360, not the screen's size), beside the video:
#      "Beach day @ 00m0S.mmms.png".
#   R. Rename in the Library: the project's saved link follows in the same step (before anything opens it), Undo puts
#      the name and the link back, and after a second rename Studio opens the project with every file readable.
#   J. A JoyBrush drawing made from a picture still shows the picture after that picture's file is renamed (drawings
#      keep their own copy).
# Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/lib_app.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
CLIPS="$FOLDER/Clips"
FILES="/sdcard/Android/data/$PKG/files"
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"
JB="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"
PID_R=emu-rename-0001
PJ="files/faditor/projects/$PID_R/project.json"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "LIB_M: $PASSN passed, $FAILN failed"; adb shell am force-stop "$PKG"; [ "$FAILN" = 0 ]; exit $?; }
clips() { adb shell "ls '$CLIPS'" | tr -d '\r'; }
wait_file() { local i; for i in $(seq 1 "${2:-30}"); do clips | grep -q -- "$1" && return 0; sleep 1; done; return 1; }
project() { adb exec-out run-as "$PKG" cat "$PJ" 2>/dev/null; }
# the Library through the debug door (all kinds, searched for the video; navigate_to_tab 2 opened Remote, run 50224261055)
library() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library --ez all true -e q "Beach" >/dev/null 2>&1;
            settle 12; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }

for p in POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE READ_MEDIA_VIDEO READ_MEDIA_IMAGES; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
command -v ffmpeg >/dev/null 2>&1 || { result "ffmpeg on the runner (makes the test video)" 0; finish; }
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=640x360:rate=30:duration=6 -f lavfi -i sine=frequency=440:duration=6 \
    -c:v libx264 -pix_fmt yuv420p -c:a aac -b:a 128k -shortest /tmp/beach.mp4 || { result "make the test video" 0; finish; }

adb shell mkdir -p "$CLIPS"
adb push /tmp/beach.mp4 "$CLIPS/Beach day.mp4" >/dev/null
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2

TREE=$(adb exec-out run-as "$PKG" cat shared_prefs/joy_folder.xml 2>/dev/null | grep -o 'content://[^<]*' | head -1 | sed 's/&amp;/\&/g')
echo "folder tree: ${TREE:-none}"
[ -n "$TREE" ] || { result "the Joy Creator folder was chosen" 0; finish; }
OLD_LINK=$(python3 - "$TREE" "Clips/Beach day.mp4" <<'PY'
import sys, urllib.parse
tree, rel = sys.argv[1], sys.argv[2]
tid = urllib.parse.unquote(tree.split("/tree/")[1])
doc = tid + ("" if tid.endswith(":") else "/") + rel
print(tree + "/document/" + urllib.parse.quote(doc, safe=""))
PY
)
echo "the project links: $OLD_LINK"
python3 - /tmp/r_project.json "$OLD_LINK" <<'PY'
import json, sys
clip = {"id": "r-clip-0000-4000-8000-000000000001", "name": "Beach day", "sourceUri": sys.argv[2], "inPointMs": 0,
        "outPointMs": 6000, "sourceDurationMs": 6000, "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0,
        "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
d = {"schemaVersion": 7, "id": "emu-rename-0001", "name": "Rename keeps links", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [clip], "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/r_project.json /data/local/tmp/r_project.json >/dev/null
adb shell "run-as $PKG mkdir -p files/faditor/projects/$PID_R && run-as $PKG cp /data/local/tmp/r_project.json $PJ"
project | grep -qF "Beach%20day.mp4" && echo "project in place" || { result "the test project was written" 0; finish; }

# ── S: save the sound from the Library's sheet ──────────────────────────────────────────────────────────────────────
adb logcat -c
library
shot library
hold_text "=Beach day" 1100 >/dev/null; settle 3
shot sheet
tap_text "Save the sound (M4A)" >/dev/null || { python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
ABI=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
if [ "$ABI" != arm64-v8a ]; then
    # Our FFmpeg is arm64 only and cannot load here (run 50226769871: NoClassDefFoundError, the app died). The sound
    # itself is proven on a phone (tools/phone-queue entry lib-keep-sound); here: the row is there and the app says so.
    settle 8
    adb logcat -d | grep -E "VideoKeep" | tail -3
    N_DEAD=$(adb logcat -d | grep -c "FATAL EXCEPTION")
    adb logcat -d | grep -q "sound not saved: Beach day.mp4" && [ "$N_DEAD" = 0 ] \
        && result "S: on this $ABI emulator FFmpeg cannot load: the sheet's Save the sound says it could not, and the app keeps running" 1 \
        || result "S: on this $ABI emulator FFmpeg cannot load: the sheet's Save the sound says it could not, and the app keeps running" 0
    echo "SKIP S: the saved sound files (FFmpeg needs arm64; proven on the phone)"
else
wait_file "Beach day - sound.m4a" 40 && result "S: 'Beach day - sound.m4a' is saved beside the video" 1 \
    || result "S: 'Beach day - sound.m4a' is saved beside the video" 0
adb logcat -d | grep -E "VideoKeep" | tail -4
adb logcat -d | grep -q "sound: M4A from audio/mp4a-latm (copied as it is)" && result "S: M4A copies the video's own AAC sound as it is" 1 \
    || result "S: M4A copies the video's own AAC sound as it is" 0
settle 3
hold_text "=Beach day" 1100 >/dev/null; settle 3
tap_text "Save the sound (MP3)" >/dev/null
wait_file "Beach day - sound.mp3" 60 && result "S: 'Beach day - sound.mp3' is saved beside the video" 1 \
    || result "S: 'Beach day - sound.mp3' is saved beside the video" 0
for f in "Beach day - sound.m4a" "Beach day - sound.mp3"; do
    adb pull "$CLIPS/$f" "/tmp/$f" >/dev/null 2>&1
    INFO=$(ffprobe -v error -select_streams a:0 -show_entries stream=codec_name:format=duration -of default=nw=1 "/tmp/$f" 2>&1 | tr '\n' ' ')
    VID=$(ffprobe -v error -select_streams v -show_entries stream=codec_type -of csv=p=0 "/tmp/$f" 2>/dev/null | head -1)
    echo "$f: $INFO video:${VID:-none}"
    DUR=$(echo "$INFO" | grep -o 'duration=[0-9.]*' | cut -d= -f2)
    WANT=aac; [ "${f##*.}" = mp3 ] && WANT=mp3
    OK=0; echo "$INFO" | grep -q "codec_name=$WANT" && [ -z "$VID" ] && python3 -c "import sys; sys.exit(0 if abs(float('${DUR:-0}')-6)<0.4 else 1)" && OK=1
    result "S: $f is $WANT sound only, the video's length (${DUR:-?} s)" "$OK"
done
fi
key 4; settle 2

# ── F: Joybot in the player saves the frame ───────────────────────────────────────────────────────────────────────────────────
library
tap_text "=Beach day" >/dev/null; settle 6
# Joybot in the player (the viewer's one-tap pill comes with the player toolkit's edit strip)
if ! tap_text "Joybot: share, edit" >/dev/null; then tap 540 700; settle 1; tap_text "Joybot: share, edit" >/dev/null; fi
settle 5
shot player_joybot
# Joybot's suggestions are a row that slides; this one may be off its right end
for i in $(seq 1 20); do   # it is the 19th button and a swipe moves the row about 350 pixels
    dump; [ -n "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Save this frame")" ] && break   # tap: only one with a size; count sees those past the edge
    adb shell input swipe 900 1954 400 1954 500; settle 1
done
tap_text "=Save this frame" >/dev/null || { shot no_frame_chip; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
wait_file "Beach day @ " 90                        # the emulator decodes the exact frame in software: slow (run 50226769871 took over 30 s)
FRAME=$(clips | grep -m1 -E '^Beach day @ [0-9]{2}m[0-9]{2}\.[0-9]{3}s\.png$')
shot player_frame
echo "frame file: ${FRAME:-none}"
[ -n "$FRAME" ] && result "F: the frame is saved beside the video, named with the exact moment ($FRAME)" 1 \
    || result "F: the frame is saved beside the video, named with the exact moment" 0
if [ -n "$FRAME" ]; then
    adb pull "$CLIPS/$FRAME" /tmp/frame.png >/dev/null 2>&1
    WH=$(python3 -c "import struct;d=open('/tmp/frame.png','rb').read(24);print('%dx%d'%struct.unpack('>II',d[16:24]))")
    result "F: the frame is the video's own size, 640x360 (got $WH; the old way saved the screen's size)" "$([ "$WH" = 640x360 ] && echo 1 || echo 0)"
fi
key 4; settle 2; key 4; settle 2                       # the chat, then the player

# ── R: rename in the Library; the project follows; Undo; open in Studio ───────────────────────────────────────────
adb logcat -c
library
hold_text "=Beach day" 1100 >/dev/null; settle 3
tap_text "=Rename" >/dev/null; settle 2
adb shell input text "BeachFinal"; settle 6
tap_text "=Rename" >/dev/null; settle 1
UNDO_TAPPED=0                                           # the Snackbar's Undo (8 s), checked below
for k in 1 2 3; do tap_text "=Undo" >/dev/null 2>&1 && { UNDO_TAPPED=1; break; }; settle 1; done
RENAMED_SEEN=$(adb logcat -d | grep -m1 -o "LIB-m3: Clips/Beach day.mp4 -> Clips/BeachFinal.mp4: [0-9]* saved thing(s) follow")
echo "rename: ${RENAMED_SEEN:-no LIB-m3 line}"
FOLLOW1=$(adb logcat -d | grep -c "Renamed Clips/Beach day.mp4 -> Clips/BeachFinal.mp4: 1 project(s) follow")
result "R: the rename pointed the project at the new name in the same step (StudioMirror said so)" "$([ "$FOLLOW1" -ge 1 ] && echo 1 || echo 0)"
settle 6
shot after_undo
echo "files after Undo: $(clips | tr '\n' '|')"
result "R: Undo was offered after the rename" "$UNDO_TAPPED"
clips | grep -qxF "Beach day.mp4" && project | grep -qF "Beach%20day.mp4" && ! project | grep -qF "BeachFinal" \
    && result "R: Undo puts back the old name and the project's old link" 1 || result "R: Undo puts back the old name and the project's old link" 0

settle 3
hold_text "=Beach day" 1100 >/dev/null; settle 3
tap_text "=Rename" >/dev/null; settle 2
adb shell input text "BeachFinal"; settle 6
tap_text "=Rename" >/dev/null; settle 6
echo "files after the rename: $(clips | tr '\n' '|')"
clips | grep -qxF "BeachFinal.mp4" && result "R: the file is renamed (BeachFinal.mp4)" 1 || result "R: the file is renamed (BeachFinal.mp4)" 0
PNOW=$(project)
echo "$PNOW" | grep -o '"sourceUri": *"[^"]*"' | head -2
echo "$PNOW" | grep -qF "BeachFinal.mp4" && ! echo "$PNOW" | grep -qF "Beach%20day.mp4" \
    && result "R: the saved project links the renamed file, before anything opens it" 1 \
    || result "R: the saved project links the renamed file, before anything opens it" 0
key 4; settle 2
adb shell am force-stop "$PKG"; settle 2
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_R" >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "INTEGRITY" && break; done
settle 2
shot studio_opened
adb logcat -d | grep "INTEGRITY" | head -4
adb logcat -d | grep -q "INTEGRITY ok: 1 source(s) readable" && ! adb logcat -d | grep -q "INTEGRITY missing" \
    && result "R: Studio opens the project after the rename with its video readable" 1 \
    || result "R: Studio opens the project after the rename with its video readable" 0
adb shell am force-stop "$PKG"; settle 2

# ── J: a JoyBrush drawing made from a picture, then the picture renamed ────────────────────────────────────────────
python3 - /tmp/jpic.png <<'PY'
import struct, sys, zlib
w, h = 1200, 900
row = b"\x00" + bytes([255, 140, 0]) * w
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY
cat > /tmp/orange.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read(); pos, idat = 8, b""
while pos < len(data):
    n, t = struct.unpack(">I4s", data[pos:pos + 8]); d = data[pos + 8:pos + 8 + n]
    if t == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", d[:10])
    if t == b"IDAT": idat += d
    pos += 12 + n
bpp = {2: 3, 6: 4}[ctype]; raw = zlib.decompress(idat); stride = w * bpp
prev = bytearray(stride); count = 0; i = 0
for y in range(h):
    f = raw[i]; line = bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
    for x in range(stride):
        a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
        if f == 1: line[x] = (line[x] + a) & 255
        elif f == 2: line[x] = (line[x] + b) & 255
        elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
        elif f == 4:
            pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
            line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    prev = line
    if y % 4: continue
    for x in range(0, w, 4):
        o = x * bpp
        if abs(line[o] - 255) < 40 and abs(line[o + 1] - 140) < 40 and line[o + 2] < 50: count += 1
print(count)
PY
adb shell mkdir -p "$FILES"
adb push /tmp/jpic.png "$FILES/jpic.png" >/dev/null
adb logcat -c
adb shell am start -n "$NEW" --es jb_test_picture jpic.png >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 5
shot jb_from_picture
BEFORE=$(python3 /tmp/orange.py "$(ls -1 "$OUT"/*.png | tail -1)")
key 3; settle 6                                          # Home: the drawing saves
adb shell am force-stop "$PKG"; settle 2
adb shell mv "$FILES/jpic.png" "$FILES/jpic-renamed.png"
adb logcat -c
adb shell am start -n "$JB" >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 5
shot jb_reopened
AFTER=$(python3 /tmp/orange.py "$(ls -1 "$OUT"/*.png | tail -1)")
echo "orange samples: drawing made $BEFORE, reopened after the picture's file was renamed $AFTER"
OK=0; [ "${BEFORE:-0}" -gt 500 ] && [ "${AFTER:-0}" -gt $((BEFORE / 2)) ] && OK=1
result "J: the JoyBrush drawing still shows its picture after the picture's file is renamed ($BEFORE then $AFTER)" "$OK"

N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash in the last part" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
