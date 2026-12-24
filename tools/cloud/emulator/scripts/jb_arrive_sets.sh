# JBR-1: arriving in JoyBrush with one's own brushes: "sets twice broken" (what each does: tools/cloud/emulator/jbarrive.py).
# Brushes are kept in the Joy Creator folder, so the app gets one first, as a person's phone has.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
python3 "$HERE_LIB/jbarrive.py" sets twice broken
