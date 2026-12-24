# The Library with a real person's mess: behind (tools/cloud/emulator/libmess.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libmess.py" behind
