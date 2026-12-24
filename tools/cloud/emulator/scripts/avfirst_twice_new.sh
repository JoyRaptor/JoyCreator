# Avatar Studio first five minutes on a fresh install: the double tap on New walk (tools/cloud/emulator/avfirst.py).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/avfirst.py" twice_new
