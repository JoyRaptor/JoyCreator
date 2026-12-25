# Rename in the Library, twelve times on a busy phone: the name field stays above the keyboard (tools/cloud/emulator/libkill.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libkill.py" field
