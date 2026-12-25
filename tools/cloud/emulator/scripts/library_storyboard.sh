# FLD-d: pin a Library picture to a Story Board from its sheet; the board file on disk; the sheet then says Unpin;
# the card carries the pin (its description says "On a Story Board"); a rename outside the app keeps the pin.
# Screen checks only: not the owner's look (the board screen itself waits for his picks).
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb shell "rm -f $F/.joycreator/boards/*"   # none left by a walk before this one on the same emulator

make_test_png /tmp/board_pic.png
printf "library walk" >> /tmp/board_pic.png   # its own picture: a pin whose file is renamed is found by content, and the other walks leave copies
adb push /tmp/board_pic.png "$F/Board test.png" >/dev/null
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 6
shot library_before
dump lib0; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "board test|story" | head -5
# hold the first card itself (the text match centres on the whole grid row)
swipe 277 410 277 410 1300; settle 4; shot sheet_pin_row
dump sheet1; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -q "Pin to Story Board"; then echo "CHECK sheet offers Pin to Story Board: PASS"; else echo "CHECK sheet offers Pin to Story Board: FAIL"; fi
tap_text "Pin to Story Board" >/dev/null 2>&1; settle 2; shot pinned_toast
dump toast; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "pinned to" | head -2
settle 4
echo "--- boards on disk"
adb shell ls -la "$F/.joycreator/boards"
B=$(adb shell ls "$F/.joycreator/boards" | tr -d '\r' | grep 'board.json' | head -1)
J=$(adb shell cat "$F/.joycreator/boards/$B" | tr -d '\r')
echo "$J"
if echo "$J" | grep -q '"rel":"Board test.png"'; then echo "CHECK board file holds the picture: PASS"; else echo "CHECK board file holds the picture: FAIL"; fi
if echo "$J" | grep -q '"fingerprint"'; then echo "CHECK pinned file fingerprinted: PASS"; else echo "CHECK pinned file fingerprinted: FAIL"; fi
dump lib1; shot library_pinned_mark
if python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "On a Story Board" | grep -q .; then echo "CHECK card says On a Story Board: PASS"; else echo "CHECK card says On a Story Board: FAIL"; fi
swipe 277 410 277 410 1300; settle 4; shot sheet_unpin_row
dump sheet2; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -q "Unpin from Story Board"; then echo "CHECK sheet then says Unpin: PASS"; else echo "CHECK sheet then says Unpin: FAIL"; fi
key 4; settle 2

# a rename in a file manager: the next Library load finds the pin again by fingerprint
adb shell mv "'$F/Board test.png'" "'$F/Sunrise.png'"
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 8
J2=$(adb shell cat "$F/.joycreator/boards/$B" | tr -d '\r')
echo "$J2"
if echo "$J2" | grep -q '"rel":"Sunrise.png"'; then echo "CHECK pin follows a rename: PASS"; else echo "CHECK pin follows a rename: FAIL"; fi
dump lib2; shot library_after_rename
if python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "On a Story Board" | grep -q .; then echo "CHECK renamed card keeps the pin: PASS"; else echo "CHECK renamed card keeps the pin: FAIL"; fi

# unpin: the board keeps existing, the file stays
swipe 277 410 277 410 1300; settle 4
tap_text "Unpin from Story Board" >/dev/null 2>&1; settle 6
J3=$(adb shell cat "$F/.joycreator/boards/$B" | tr -d '\r')
if echo "$J3" | grep -q '"rel"'; then echo "CHECK unpin takes it off: FAIL"; else echo "CHECK unpin takes it off: PASS"; fi
if adb shell ls "'$F/Sunrise.png'" >/dev/null 2>&1; then echo "CHECK file untouched by unpin: PASS"; else echo "CHECK file untouched by unpin: FAIL"; fi
shot library_unpinned
echo "script done"
