# Undo of a Trash in a picked folder: film and picture back in their rooms; the old folder sentence (libback.py). Emulator only; it clears the app first. Sourced by run.sh.
# limit: 1200
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/libback.py" only-emulator || exit 1
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libback.py" outside
