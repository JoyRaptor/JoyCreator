# The first run, the lobby and the Library with the least room (tinyside: tools/cloud/emulator/libsmall.py). It clears the app first.
# Then: python tools/cloud/emulator/access_faults.py <its folder> cut reach small
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 "$HERE_LIB/libsmall.py" tinyside
