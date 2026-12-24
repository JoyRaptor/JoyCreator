# The first ten seconds: first (tools/cloud/emulator/start_clock.py). It wipes the app and the test folder.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/start_clock.py" first
