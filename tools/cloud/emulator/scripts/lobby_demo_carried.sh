# LOB-DEMO: for a build with a studio.mp4 in its assets: it plays from inside the app (tools/cloud/emulator/lobdemo.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/lobdemo.py" carried
