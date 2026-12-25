# A project and a picture trashed one right behind the other: each Undo brings back its own (libback.py). Emulator only; it clears the app first. Sourced by run.sh.
# limit: 1200
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/libback.py" only-emulator || exit 1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libback.py" behind
