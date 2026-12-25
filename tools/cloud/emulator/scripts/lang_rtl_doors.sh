# Right to left, room by room or tool by tool, at the usual text size: access.py says what is done.
# Needs a build with isPseudoLocalesEnabled. Then: python tools/cloud/emulator/access_faults.py <its folder> cut reach
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro   # a new app opens its welcome instead of the rooms
python3 "$HERE_LIB/access.py" doors 1.0 lang=ar-XB
bad=$?
python3 "$HERE_LIB/lobby_top.py" "$OUT/001_lobby.png" || bad=1
python3 "$HERE_LIB/strip_order.py" "$(ls "$OUT"/access/*_spritelab.xml | head -1)" || bad=1
exit $bad
