# title room, first five minutes on a fresh install: the toddler walk (tools/cloud/emulator/mtfirst.py).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/mtfirst.py" title_toddler
