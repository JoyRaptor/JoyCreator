# BIM-h: the brush import hunt: wrongly named, empty and packed files, a set taken out and back, a kill half way, a full
# phone, hundreds of brushes (what each does: tools/cloud/emulator/jbarrive.py).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
python3 "$HERE_LIB/jbarrive.py" wrong remove kill fullphone many
