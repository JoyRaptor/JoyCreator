# Debug RoomDoor's Library extras (for phone-queue scripts that can't dump the screen): all kinds + search + open the
# first match's sheet; the Library logs what it shows and where each sheet row is (tag LibraryDoor). Then pin by those
# logged coordinates, reopen and check the pin shows and the row says Unpin. Also: the remembered chip is ignored.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
make_test_png /tmp/door_pic.png
adb push /tmp/door_pic.png "$F/zz STORYBOARD TEST.png" >/dev/null
adb push /tmp/door_pic.png "$F/Other picture.png" >/dev/null
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"

# leave the Library on another chip first, as a person would
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 8
tap_text "=Projects" >/dev/null 2>&1; settle 3; shot left_on_projects
key 4; settle 2

adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "STORYBOARD" --ez sheet true >/dev/null; settle 12
shot door_sheet
adb logcat -d -s LibraryDoor:I | tee /tmp/door1.txt
if grep -q "shown 1: zz STORYBOARD TEST |" /tmp/door1.txt; then echo "CHECK door shows only the search match, all kinds: PASS"; else echo "CHECK door shows only the search match, all kinds: FAIL"; fi
XY=$(grep -o "row Pin to Story Board at [0-9]*,[0-9]*" /tmp/door1.txt | tail -1 | sed 's/.* at //')
if [ -n "$XY" ]; then echo "CHECK sheet row position logged ($XY): PASS"; else echo "CHECK sheet row position logged: FAIL"; fi
if [ -n "$XY" ]; then adb shell input tap ${XY%,*} ${XY#*,}; fi
settle 6
B=$(adb shell ls "$F/.joycreator/boards" 2>/dev/null | tr -d '\r' | grep 'board.json' | head -1)
J=$(adb shell cat "$F/.joycreator/boards/$B" 2>/dev/null | tr -d '\r')
echo "$J"
if echo "$J" | grep -q '"rel":"zz STORYBOARD TEST.png"'; then echo "CHECK pinned by logged coordinates: PASS"; else echo "CHECK pinned by logged coordinates: FAIL"; fi

adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "STORYBOARD" --ez sheet true >/dev/null; settle 12
shot door_sheet_again
adb logcat -d -s LibraryDoor:I | tee /tmp/door2.txt
if grep -q "zz STORYBOARD TEST \[pinned\]" /tmp/door2.txt; then echo "CHECK door says the card is pinned: PASS"; else echo "CHECK door says the card is pinned: FAIL"; fi
XY2=$(grep -o "row Unpin from Story Board at [0-9]*,[0-9]*" /tmp/door2.txt | tail -1 | sed 's/.* at //')
if [ -n "$XY2" ]; then echo "CHECK sheet then says Unpin ($XY2): PASS"; adb shell input tap ${XY2%,*} ${XY2#*,}; else echo "CHECK sheet then says Unpin: FAIL"; fi
settle 6
J2=$(adb shell cat "$F/.joycreator/boards/$B" 2>/dev/null | tr -d '\r')
if echo "$J2" | grep -q '"rel"'; then echo "CHECK unpin by logged coordinates: FAIL"; else echo "CHECK unpin by logged coordinates: PASS"; fi

# a plain door afterwards leaves the person's own filter alone (the request was taken once)
adb logcat -c
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 8
if adb logcat -d -s LibraryDoor:I | grep -q "shown"; then echo "CHECK plain door logs nothing: FAIL"; else echo "CHECK plain door logs nothing: PASS"; fi
shot plain_door
echo "script done"
