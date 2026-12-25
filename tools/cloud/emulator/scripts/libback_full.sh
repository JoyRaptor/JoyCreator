# Undo of a Trash with a full card: nothing left there, still in the Trash (libback.py). Emulator only; it clears the app first. Sourced by run.sh.
# limit: 1200
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/libback.py" only-emulator || exit 1
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
# the time limit ends python without its own clean-up: the card, and the filler on it, go here too
trap 'adb shell sm set-virtual-disk false' EXIT
trap 'exit 143' TERM
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libback.py" full
