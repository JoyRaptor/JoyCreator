# Files a badly behaved app shares in (tools/cloud/emulator/share_awkward.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/share_awkward.py"
