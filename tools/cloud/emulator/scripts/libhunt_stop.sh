# A share of 200 somebody tries to close, then stops (tools/cloud/emulator/libhunt.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libhunt.py" stop
