# A two-minute film from nothing by one thumb: ten clips, a song, two titles, a voice (tools/cloud/emulator/stfirst.py).
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/stfirst.py" twomin
