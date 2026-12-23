# Studio's first five minutes on a fresh install, as a pro: touches counted to a shared film (tools/cloud/emulator/stfirst.py).
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/stfirst.py" pro
