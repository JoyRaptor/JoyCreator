# Joybot's look: picked in his settings and worn everywhere (tools/cloud/emulator/jblook.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/jblook.py"
