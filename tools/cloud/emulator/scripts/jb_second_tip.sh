# BRA-c, PRV-a: Photoshop brushes with a second tip beside the same tip alone, and their pictures in the brush editor (jbarrive.py).
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
python3 "$HERE_LIB/jbarrive.py" second
