# The Lobby's and the Library's first five minutes on a fresh install, a drawing nobody touched (tools/cloud/emulator/lobfirst.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/lobfirst.py" blank
