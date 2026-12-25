# Studio's note about a film over 25 MB: Ask Joybot, and Studio left before it comes (libback.py). Emulator only; it clears the app first. Sourced by run.sh.
# limit: 1500
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/libback.py" only-emulator || exit 1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libback.py" large
