# JoyBrush seen from the outside: the "export_empty" walk (what it does: tools/cloud/emulator/jbout.py).
# It exports, so the app gets a Joy Creator folder first, as a person's phone has.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
python3 "$HERE_LIB/jbout.py" export_empty
