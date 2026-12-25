# JoyBrush seen from the outside: the "boards" walk (many boards on one page, turned, removed, undone, killed mid-resize).
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
choose_folder || echo "choose_folder stopped early" >> "$OUT/result.txt"
settle 3
python3 "$HERE_LIB/jbout.py" boards
