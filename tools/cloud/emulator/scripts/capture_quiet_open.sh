# FIRST10-a: opening the app does not start the recorder (tools/cloud/emulator/quiet_open.py). It wipes the app and the test folder. Named capture_* so the emulated camera is on.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/quiet_open.py"
