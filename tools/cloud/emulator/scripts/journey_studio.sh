# A whole new-user journey (studio), pictured screen by screen (tools/cloud/emulator/journeys.py).
# limit: 1700 seconds
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/journeys.py" studio
