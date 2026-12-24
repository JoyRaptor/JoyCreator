# LOB-DEMO: the lobby's demo clips, with none, with three, and once the person has work of their own (tools/cloud/emulator/lobdemo.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/lobdemo.py" none play own
