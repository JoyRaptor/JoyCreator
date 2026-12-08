# TextLab rows 86 and 87 again, looking hard at what is drawn with the keyboard up: no tap unless the keyboard is
# missing, pictures over a long wait, then typed letters (which force the box to redraw). HALF=1 = half the pixels.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
if [ "${HALF:-1}" = 1 ]; then adb shell wm size 540x1110; adb shell wm density 158; settle 8; fi
open_tl() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
    settle "${1:-20}"
    if [ "${HALF:-1}" = 1 ]; then tap 270 200; else tap 540 400; fi
    settle 4
}
patient() { local i; for i in 1 2 3 4 5 6; do has "$1" && return 0; settle 5; done; return 1; }
# look <row>: the box over time, with what the window manager says
look() {
    local n="row0$1"
    settle 6; shot "${n}_t1"; dump "${n}_t1"
    echo "$n t1 $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1) box=$(box_point)" | tee -a "$OUT/real.txt"
    if ! kbd_up; then judge "$1" up; fi
    settle 20; shot "${n}_t2"
    echo "$n t2 box=$(box_point)" | tee -a "$OUT/real.txt"
    adb shell input text abc; settle 10; shot "${n}_typed"; dump "${n}_typed"
    echo "$n typed box=$(box_point)" | tee -a "$OUT/real.txt"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -12
    adb shell dumpsys window windows | grep -E "Window #|mFrame=|mHasSurface|isReadyForDisplay|mViewVisibility" > "$OUT/${n}_windows.txt"
    key 4; settle 10; shot "${n}_kbd_closed"
    key 4; settle 5
}
open_tl 45
patient "More:" && go "More:" 8
patient "Save as a new look"
go "Save as a new look" 3
look 86

# keep one, so there is a look of one's own to rename
open_tl
patient "More:" && go "More:" 8
patient "Save as a new look"; go "Save as a new look" 8
patient "=Save"
if kbd_up; then shot keep_kbd; fi
go "=Save" 15
shot after_save
open_tl
patient "More:" && go "More:" 8
patient "Rename"; go "Rename" 3
look 87
finish
