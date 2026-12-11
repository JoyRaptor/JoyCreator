# LIB-sheet (12-11): every row of the Library item sheet can be reached on a short screen. 349 on the Fold's inner panel
# found Move to Trash below the bottom edge; on a phone turned sideways the sheet is taller than the screen and had no
# scroll, so its last rows could not be reached at all. Emulator only: the phones' rotation lock is the owner's.
# Steps: a TEST video in the folder -> the phone turned sideways -> the Library door opens that picture's sheet ->
# drag the sheet up and scroll it the way a person would -> Move to Trash must come fully on screen -> tap it twice ->
# the picture leaves its place. Upright again at the end.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
# a video: its sheet has the most rows (a picture's five fit even sideways; 349 was a camera take)
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=30:duration=4" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/sheet_clip.mp4
adb push /tmp/sheet_clip.mp4 "$F/zz SHEETTEST.mp4" >/dev/null
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
ORIG_FONT=$(adb shell settings get system font_scale 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
    adb shell settings put system font_scale "${ORIG_FONT:-1.0}"
}
trap restore_rotation EXIT
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
# a larger system font (Settings > Display > Font size), as many people use: a video's eight rows only just fit
# sideways at 1.0 (Move to Trash centred 1009 of 1080), so 1.3 shows whether the sheet copes when they do not
adb shell settings put system font_scale 1.3
settle 6
# the screen as it shows now: "W H" (wm size reports the natural, upright size)
read -r SW SH <<< "$(adb shell dumpsys window displays | tr -d '\r' | grep -o 'cur=[0-9]*x[0-9]*' | head -1 | sed 's/cur=//; s/x/ /')"
echo "screen now ${SW}x${SH}"
if [ -n "$SH" ] && [ "$SW" -gt "$SH" ]; then echo "CHECK the screen is sideways (${SW}x${SH}): PASS"; else echo "CHECK the screen is sideways (${SW}x${SH}): FAIL"; fi

adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "SHEETTEST" --ez sheet true >/dev/null; settle 12
shot sheet_1_opened
adb logcat -d -s LibraryDoor:I | tee /tmp/sheet_door.txt
if grep -q "LibraryDoor: row " /tmp/sheet_door.txt; then echo "CHECK the sheet opened (rows logged): PASS"; else echo "CHECK the sheet opened (rows logged): FAIL"; echo "script done"; exit 0; fi
if grep -q "shown 1: zz SHEETTEST |" /tmp/sheet_door.txt; then echo "CHECK the door opens the TEST picture's sheet: PASS"; else echo "CHECK the door opens the TEST picture's sheet: FAIL"; fi

# fully on screen: top >= 0 and bottom <= the screen height; prints "cx cy" or nothing
on_screen() {
    dump "$1"
    python3 - "$SH" <<'PY'
import re, sys, xml.etree.ElementTree as ET
h = int(sys.argv[1] or 0)
try:
    root = ET.parse('/tmp/ui.xml').getroot()
except Exception:
    sys.exit(0)
for n in root.iter('node'):
    if n.get('text', '') == 'Move to Trash':
        b = list(map(int, re.findall(r'\d+', n.get('bounds', ''))))
        if len(b) == 4 and b[1] >= 0 and b[3] <= h and b[3] > b[1]:
            print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            break
PY
}

# a person drags the sheet up by its top, then scrolls what it holds; up to four tries
CX=$(( SW / 2 ))
XY=$(on_screen sheet_try0)
for i in 1 2 3 4; do
    [ -n "$XY" ] && break
    swipe "$CX" $(( SH * 80 / 100 )) "$CX" $(( SH * 20 / 100 )) 500; settle 2
    XY=$(on_screen "sheet_try$i")
done
shot sheet_2_scrolled
if [ -n "$XY" ]; then echo "CHECK Move to Trash comes fully on screen sideways ($XY): PASS"; else echo "CHECK Move to Trash comes fully on screen sideways: FAIL"; fi

if [ -n "$XY" ]; then
    tap ${XY% *} ${XY#* }; settle 2      # arms the row ("Tap again to move to Trash"), which stays where it is
    if find_ui "Tap again to move to Trash" | grep -q .; then echo "CHECK the row arms: PASS"; else echo "CHECK the row arms: FAIL"; fi
    tap ${XY% *} ${XY#* }; settle 10
fi
shot sheet_3_after
if [ -z "$XY" ]; then echo "CHECK the picture left its place after Move to Trash: FAIL (never tapped)"
elif adb shell "ls '$F/zz SHEETTEST.mp4'" 2>/dev/null | tr -d '\r' | grep -q 'zz SHEETTEST.mp4'; then echo "CHECK the picture left its place after Move to Trash: FAIL"
else echo "CHECK the picture left its place after Move to Trash: PASS"; fi
restore_rotation
settle 4
shot sheet_4_upright
echo "script done"
