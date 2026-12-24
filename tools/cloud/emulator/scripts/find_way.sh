# Finding a thing again, from the lobby and in the Library (tools/cloud/emulator/find_way.py). It wipes the app and the test folder.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/find_way.py"
