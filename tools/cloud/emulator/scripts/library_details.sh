# FR1-f (12-23): the Library's Details sheet, old and new builds alike (the old one has it for films only).
# Made-up files in the TEST folder: a film held upright (its file is sideways and says "turn me") with a date, a place and
# sound; a silent film; a photo; a sound; a film that is only rubbish. Each one's sheet is opened by the debug Library door,
# Details is tapped, and the words on the sheet are read. VERDICT lines: upright, facts, silent, photo, sound, broken, copy.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
W=$(mktemp -d)
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1920x1080:rate=30:duration=14" -f lavfi -i "sine=frequency=440:duration=14:sample_rate=48000" \
    -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -ac 2 "$W/flat.mp4"
ffmpeg -loglevel error -y -display_rotation 90 -i "$W/flat.mp4" -c copy -metadata location="+48.8584+002.2945/" \
    -metadata creation_time="2026-11-05T09:30:00Z" "$W/up.mp4" 2>/dev/null \
  || ffmpeg -loglevel error -y -i "$W/flat.mp4" -c copy -metadata:s:v rotate=90 -metadata location="+48.8584+002.2945/" \
    -metadata creation_time="2026-11-05T09:30:00Z" "$W/up.mp4"
echo "INFO the upright film: $(ffprobe -v error -show_entries stream=width,height:stream_side_data=rotation:format_tags -of compact "$W/up.mp4" | tr '\n' ' ')"
ffmpeg -loglevel error -y -f lavfi -i "mandelbrot=size=640x360:rate=24" -t 5 -c:v libx264 -preset ultrafast -pix_fmt yuv420p "$W/silent.mp4"
ffmpeg -loglevel error -y -f lavfi -i "mandelbrot=size=1600x1200" -frames:v 1 "$W/photo.jpg"
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=330:duration=65:sample_rate=44100" -ac 1 "$W/song.mp3"
head -c 60000 /dev/urandom > "$W/broken.mp4"
adb push "$W/up.mp4" "$F/zz UPRIGHT TEST.mp4" >/dev/null
adb push "$W/silent.mp4" "$F/zz SILENT TEST.mp4" >/dev/null
adb push "$W/photo.jpg" "$F/zz PHOTO TEST.jpg" >/dev/null
adb push "$W/song.mp3" "$F/zz SONG TEST.mp3" >/dev/null
adb push "$W/broken.mp4" "$F/zz BROKEN TEST.mp4" >/dev/null
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"

# details NAME PICTURE: opens the file's sheet, taps Details, leaves the words in $OUT/words_PICTURE.txt; false when it has no Details
details() {
    adb logcat -c
    adb shell am start -n "$DOOR" -e room library --ez all true -e q "$1" --ez sheet true >/dev/null; settle 12
    adb logcat -d -s LibraryDoor:I > /tmp/d.txt
    local xy; xy=$(grep -o "row Details at [0-9]*,[0-9]*" /tmp/d.txt | tail -1 | sed 's/.* at //')
    [ -n "$xy" ] || { shot "${2}_no_details"; key 4; settle 2; return 1; }
    adb shell input tap "${xy%,*}" "${xy#*,}"; settle 7
    shot "$2"; dump "$2" >/dev/null 2>&1
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/words_$2.txt" 2>/dev/null
    return 0
}
has() { grep -qF -- "$2" "$OUT/words_$1.txt"; }
all() { local n=$1 w; shift; for w in "$@"; do has "$n" "$w" || { echo "missing: $w"; return 1; }; done; }

if details UPRIGHT upright; then
    if has upright "1080 × 1920" || has upright "1080 x 1920"; then say "VERDICT PASS upright: the size is written as it shows (1080 by 1920)"; else say "VERDICT FAIL upright: not written as it shows"; fi
    if m=$(all upright "0:14" "1080p" "30 fps" "H.264" "Stereo" "48 kHz" "48.85" "2.29" "JoyCreatorTest" "zz UPRIGHT TEST.mp4"); then
        say "VERDICT PASS facts: length, size, speed, format, sound, place, folder and name are on it"; else say "VERDICT FAIL facts: $m"; fi
    tap_text "Copy" >/dev/null 2>&1; settle 1; shot upright_copied
    if dump copied >/dev/null 2>&1 && python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qi "copied"; then say "VERDICT PASS copy: it says the details were copied"; else say "INFO copy: the message was not caught (upright_copied.png)"; fi
else say "VERDICT FAIL upright: no Details for a film"; fi
key 4; settle 2
if details SILENT silent && m=$(all silent "0:05" "360p" "24 fps" "No sound" "None saved with it"); then say "VERDICT PASS silent: says there is no sound and no place"; else say "VERDICT FAIL silent: ${m:-no sheet}"; fi
key 4; settle 2
if details PHOTO photo && m=$(all photo "2 MP" "1600 × 1200" "JPEG"); then say "VERDICT PASS photo"; else say "VERDICT FAIL photo: ${m:-no Details for a photo}"; fi
key 4; settle 2
m=""
if details SONG song && m=$(all song "1:05" "Mono" "44.1 kHz" "MP3"); then say "VERDICT PASS sound"; else say "VERDICT FAIL sound: ${m:-no Details for a sound}"; fi
key 4; settle 2
m=""
if details BROKEN broken && m=$(all broken "won't open"); then say "VERDICT PASS broken: says it won't open"; else say "VERDICT FAIL broken: ${m:-no sheet}"; fi
key 4; settle 2
adb logcat -d -b crash | grep -A6 "FATAL" | grep "$PKG" | head -3 > /tmp/crash.txt
if [ -s /tmp/crash.txt ]; then say "VERDICT FAIL crash: $(cat /tmp/crash.txt)"; else say "VERDICT PASS no crash"; fi
rm -r "$W"
echo "script done"
