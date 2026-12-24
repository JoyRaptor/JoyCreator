# Ten files shared in at once, one of them unreadable (tools/cloud/emulator/libhunt.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libhunt.py" ten
