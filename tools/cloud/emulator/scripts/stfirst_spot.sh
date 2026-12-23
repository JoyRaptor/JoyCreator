# The owner's rule for where a new clip goes, 12-23: after the one just added, until the playhead is moved (tools/cloud/emulator/stfirst.py).
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/stfirst.py" spot
