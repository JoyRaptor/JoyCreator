# "Films and space" on the graffiti print, phone and tablet, normal and largest text, and other rooms with the print beside it (tools/cloud/emulator/spacelook.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
command -v ffmpeg >/dev/null || sudo apt-get install -y ffmpeg >/dev/null 2>&1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/spacelook.py"
