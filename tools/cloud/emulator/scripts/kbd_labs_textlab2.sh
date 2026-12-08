# TextLab rows 86 and 87. The room's software drawing starves the screen at full size (a pop-up takes 10 s and more to
# appear and uiautomator gives up), so after the folder is chosen the screen runs at half the pixels with the same dp,
# as vislab_wide.sh does: the same layout, four times less to draw.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
adb shell wm size 540x1110
adb shell wm density 158
settle 8
open_tl() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
    settle "${1:-20}"
    tap 270 200; settle 4      # hold the look still
}
# patient <needle>: wait (up to about two minutes) for it to be readable on screen
patient() {
    local i
    for i in 1 2 3 4 5 6; do has "$1" && return 0; settle 5; done
    return 1
}
open_tl 45
shot textlab_open
patient "More:" && go "More:" 8
patient "Save as a new look"; shot more
go "Save as a new look" 10
patient "=Cancel"; shot save_as_open
judge 86 up && { settle 8; shot row086_later; list_ui save_as_typing 30; }

# keep it under its offered name, so there is a look of one's own to rename
close_kbd
go "=Save" 15
shot after_save; list_ui after_save 20
patient "More:" && go "More:" 8
patient "Rename"; shot more_own; list_ui more_own 30
go "Rename" 10
patient "=Cancel"; shot rename_open
judge 87 up && { settle 8; shot row087_later; }
finish
