# TextLab rows 85-88 (the room is locked upright). Row 87 needs a look of the person's own, so a Joy Creator folder
# is chosen first and row 86 saves one.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
open_tl() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
    settle 15
    tap 540 400; settle 2      # tap the look: it holds still, so the screen can be read
}
open_tl
settle 45                      # the first visit draws the chips' pictures: let that end
shot textlab_open
judge 85 up 0
settle 8; shot row085_later
close_kbd

open_tl
go "More:" 4 && go "Save as a new look" 4 && judge 86 up && {
    close_kbd
    go "=Save" 8
}
shot after_save; list_ui after_save 30
go "More:" 4
shot more2; list_ui more2 30
go "Rename…" 4 && judge 87 up && leave

open_tl
tap_text "Coats" >/dev/null 2>&1; settle 3
for i in 1 2 3 4 5 6 7 8; do
    has "change the colour" && break
    swipe 540 1900 540 1300 500; settle 1
done
shot colour_row; list_ui colour_row 70
go "change the colour" 5 && { shot colour_dialog; list_ui colour_dialog 30; judge 88 up -1 && { settle 4; shot row088_later; leave; }; }
finish
