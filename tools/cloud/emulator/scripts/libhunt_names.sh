# Rename to a taken name, to signs only, and Undo letter for letter (tools/cloud/emulator/libhunt.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libhunt.py" names
