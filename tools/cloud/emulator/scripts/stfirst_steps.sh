# The rule for a new clip, one hand-sized step at a time: add, look, add, move the playhead, add (tools/cloud/emulator/stfirst.py).
# limit: 1900 seconds
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/stfirst.py" steps
