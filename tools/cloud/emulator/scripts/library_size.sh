# P083 + FILE-d (12-09): the Library's sort button cycles to Biggest first; grid cards then lead with their size,
# list rows always show it, projects included. Screen checks only: not the owner's look.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

# three files of very different sizes in the folder, and a project
adb shell mkdir -p "$F/Images"
make_test_png /tmp/joy_small.png; adb push /tmp/joy_small.png "$F/Images/Small picture.png" >/dev/null
adb shell "dd if=/dev/urandom of='$F/Images/Big picture.png' bs=1024 count=4096" >/dev/null 2>&1
adb shell "dd if=/dev/urandom of='$F/Images/Middle picture.png' bs=1024 count=600" >/dev/null 2>&1
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 14
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 8
shot library_newest
dump lib; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "sort|biggest|newest|name" | head -8
tap_text "Sorted newest first" >/dev/null 2>&1; settle 3; shot library_by_name
tap_text "Sorted by name" >/dev/null 2>&1; settle 4; shot library_biggest_grid
dump biggest; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "picture|untitled|MB|kB|biggest" | head -12
tap_text "library_view" >/dev/null 2>&1; settle 4; shot library_biggest_list
dump list; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "picture|untitled|MB|kB" | head -12
tap_text "Biggest first" >/dev/null 2>&1; settle 3; shot library_back_to_newest
echo "script done"
