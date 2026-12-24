# FILE-b: work that lived only in the app comes into the folder (tools/cloud/emulator/fileb_roots.py). It wipes the app and the test folder.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/fileb_roots.py"
