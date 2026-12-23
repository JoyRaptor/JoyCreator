# The owner's two picks of 12-23: Move it to the end, End it with the film (tools/cloud/emulator/stfirst.py).
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/stfirst.py" picks
