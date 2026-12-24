# HYG5-b: the webcam bubble's buttons fade, the Screenshot shortcut saves (tools/cloud/emulator/hyg5b_rest.py). It wipes the app.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/hyg5b_rest.py"
