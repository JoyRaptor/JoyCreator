# DOC-1 polish walk: ONE document (doc_talk.md, as written in Obsidian, with a picture beside it) seen in the Library, over
# the camera, on a JoyBrush page and in a film, then changed by "another app" (adb writes the file) while each room is open.
# Screenshots are the evidence for the look; PASS/FAIL lines cover the changed file. Named capture_* so emulator.yml turns
# the emulated camera on.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
F=/sdcard/Documents/JoyCreatorTest
N=zzTalk
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell mkdir -p "$F/Pictures"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
python3 - /tmp/boat.png <<'PY'
import struct, sys, zlib
w, h = 900, 500
rows = b""
for y in range(h):
    rows += b"\0"
    for x in range(w):
        px = (250 - y // 4, 170 - y // 8, 90 + y // 4) if y < 320 else (20, 70 + (x // 30 + y // 12) % 2 * 12, 110)
        if 300 <= y <= 350 and abs(x - 450) < 170 - (y - 300): px = (70, 40, 25)
        if 120 <= y < 300 and 450 <= x < 450 + (y - 120) * 2 // 3: px = (245, 240, 225)
        rows += bytes(px)
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))
PY
adb push /tmp/boat.png "$F/Pictures/boat.png" >/dev/null
adb push "$HERE_LIB/doc_talk.md" "$F/$N.md" >/dev/null
touch_file() {   # another app saves the file: one line changed near the top
    sed "s/^A page of a talk.*/OUTSIDE $1 changed this line. &/" "$HERE_LIB/doc_talk.md" > /tmp/touched.md
    adb push /tmp/touched.md "$F/$N.md" >/dev/null
}
up() { swipe $((W / 2)) $((H * ${1:-70} / 100)) $((W / 2)) $((H * ${2:-35} / 100)) 900; settle 3; }
outside() {   # outside <room>: the file changes under the open room; the shared watcher must say so
    adb logcat -c; touch_file "$1"; settle 8; shot "$2"
    adb logcat -d -s DocWatch:I | tail -4
    if adb logcat -d -s DocWatch:I | grep -q "changed outside"; then say "PASS $1: a change made in another app shows while it is open"
    else say "FAIL $1: a change made in another app is not picked up while it is open"; fi
}

# ---- Library: the editor and its Read side
adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q $N --ez sheet true >/dev/null; settle 12
XY=$(adb logcat -d -s LibraryDoor:I | grep -o "row Open at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
[ -n "$XY" ] && adb shell input tap ${XY%,*} ${XY#*,}; settle 6
shot lib_1_edit
tap_text "Read it as a page" >/dev/null 2>&1; settle 5
shot lib_2_read
up; shot lib_3_read; up; shot lib_4_read; up; shot lib_5_read
outside library lib_6_after_outside
key 4; settle 4
if adb shell cat "$F/$N.md" | grep -q "OUTSIDE library"; then say "PASS library: leaving keeps the other app's words"; else say "FAIL library: leaving wrote over the other app's words"; fi

# ---- Capture: the teleprompter
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 9
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done
tap_text "Record with the camera" >/dev/null 2>&1; settle 2
tap_text "Hide the picture" >/dev/null 2>&1; settle 3
tap_text "Show the teleprompter" >/dev/null; settle 5; shot cap_1_picker
tap_text "$N.md" >/dev/null; settle 6; shot cap_2_top
for i in 3 4 5; do swipe $((W / 2)) $((H * 31 / 100)) $((W / 2)) $((H * 15 / 100)) 1500; settle 3; shot cap_${i}_down; done
outside capture cap_6_after_outside
tap_text "Look, size and mirror" >/dev/null; settle 3; shot cap_7_look; key 4; settle 2
tap_text "Show the words as a ticker" >/dev/null; settle 3; shot cap_8_ticker

# ---- JoyBrush: the document board
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 14
tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3; shot jb_1_tools
tap_text "=Document board" >/dev/null 2>&1 || tap_text "Document board" >/dev/null 2>&1; settle 3
swipe $((W * 14 / 100)) $((H * 20 / 100)) $((W * 80 / 100)) $((H * 78 / 100)) 900; settle 5; shot jb_2_picker
tap_text "$N" >/dev/null 2>&1; settle 7; shot jb_3_board
tap_text "=Apply" >/dev/null 2>&1 && settle 4
shot jb_4_applied; dump jb_4_applied >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -50
outside joybrush jb_5_after_outside
key 3; settle 4

# ---- Studio: the document in a film
adb shell am force-stop "$PKG"; launch_app; settle 9
tap_text "Studio" >/dev/null 2>&1; settle 4
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 10
tap_text "=Add" >/dev/null 2>&1; settle 3; shot stu_1_add
tap_text "=Document" >/dev/null 2>&1 || tap_text "Document" >/dev/null 2>&1; settle 6; shot stu_2_picker
tap_text "$N" >/dev/null 2>&1; settle 8; shot stu_3_drawer
up 88 66; shot stu_4_drawer_down
up 88 66; shot stu_5_drawer_down
dump stu_drawer >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
for i in 1 2 3 4 5 6 7 8; do tap_text "=Outline" >/dev/null 2>&1; settle 5; dump o >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "tap a heading" | grep -qv '^0$' && break; done; shot stu_6_outline
tap_text "=What to say" >/dev/null 2>&1; settle 5; shot stu_7_jumped
outside studio stu_8_after_outside
if adb logcat -d -b crash | grep -q "com.fadcam"; then say "FAIL the app crashed"; adb logcat -d -b crash | tail -40; else say "PASS no crash"; fi
cat "$OUT/result.txt"
