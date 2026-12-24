# Put back when the folder has gone or the name is taken, and odd names letter for letter (tools/cloud/emulator/libhunt.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libhunt.py" back
