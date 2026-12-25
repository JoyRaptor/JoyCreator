# The app closed in the middle of a rename: nothing is lost and the next start finishes or says it (tools/cloud/emulator/libkill.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libkill.py" rename
