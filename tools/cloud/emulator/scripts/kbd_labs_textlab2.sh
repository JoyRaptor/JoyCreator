# TextLab rows 86 and 87. The room is often too busy for uiautomator right after the More sheet opens, so the buttons
# are tapped at their places on the 1080x2220 screen (read from an earlier picture) and every step is photographed.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
open_tl() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
    settle "${1:-20}"
    tap 540 400; settle 3
}
open_tl 60
tap 937 97; settle 8; shot more
tap 400 1982; settle 10; shot save_as_open
judge 86 up && { settle 8; shot row086_later; }

# row 87: keep an own copy (the Save button), then rename it from More and, failing that, from its name
open_tl
tap 781 97; settle 12; shot after_save_button
open_tl
shot own_look
tap 937 97; settle 10; shot more_own
list_ui more_own 30
if has "Rename"; then
    go "Rename" 8
else
    key 4; settle 3
    tap 250 97; settle 10
fi
shot rename_open
judge 87 up && { settle 8; shot row087_later; }
finish
