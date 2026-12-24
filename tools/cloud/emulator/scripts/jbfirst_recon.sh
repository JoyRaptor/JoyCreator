# JoyBrush's first five minutes on a fresh install: what a stranger sees, screen by screen (tools/cloud/emulator/jbfirst.py).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/jbfirst.py" recon
