# TextLab rows 85-88 (the room is locked upright). Row 87 needs a look of the person's own, so a Joy Creator folder
# is chosen first and row 86 saves one.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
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
shot textlab_open
judge 85 up 0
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
found=0
for g in "=Shape •" "Coats" "Material" "Light •" "Sides" "Wear" "Depth"; do
    tap_text "$g" >/dev/null 2>&1; settle 2
    for i in 1 2 3 4 5 6 7 8; do
        dump
        if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "\| [^|]*colour[^|]*\| [^|]* True"; then found=1; break; fi
        swipe 540 1900 540 1300 500; settle 1
    done
    [ "$found" = 1 ] && break
done
shot colour_row; list_ui colour_row 70
tap_text "colour" >/dev/null 2>&1; settle 4
shot colour_dialog; list_ui colour_dialog 30
judge 88 up -1 && leave
finish
