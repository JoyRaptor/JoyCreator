# "Films and space": what it says is there, and freeing some up frees that and nothing else (tools/cloud/emulator/spacepage.py). It clears the app first.
. "$HERE_LIB/lib_app.sh"
command -v ffmpeg >/dev/null || sudo apt-get install -y ffmpeg >/dev/null 2>&1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/spacepage.py"
