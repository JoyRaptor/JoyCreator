# TextLab rows 86 and 87 once the room is quiet. On the emulator each shelf picture takes tens of seconds to draw
# and starves the screen, so a pop-up can be laid out but not yet painted. Here the room is left open until the
# shelf pictures are made, then the pop-up is opened and watched. ROW = 86 | 87.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
ROW="${ROW:-86}"
T0=$(date +%s)
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
adb shell wm size 540x1110; adb shell wm density 158; settle 8
adb logcat -G 4M
made() { adb logcat -d -s TextLab | grep -c "preview .* made"; }
start_tl() {
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
}
patient() { local i; for i in 1 2 3 4 5 6; do has "$1" && return 0; settle 5; done; return 1; }

adb shell am force-stop "$PKG"; settle 2
start_tl
last=-1; same=0
limit=${WARM_UNTIL:-450}
while [ "$limit" -gt 0 ] && [ $(( $(date +%s) - T0 )) -lt "$limit" ]; do
    settle 20
    n=$(made)
    if [ "$n" = "$last" ]; then same=$((same + 1)); else same=0; fi
    last=$n
    [ "$same" -ge 4 ] && [ "$n" -gt 0 ] && break
done
echo "shelf pictures made: $last after $(( $(date +%s) - T0 )) s" | tee -a "$OUT/real.txt"
shot warm
tap 270 200; settle 3

open_item() {
    patient "More:" && go "More:" 5
    patient "$1" && go "$1" 3
}
if [ "$ROW" = 87 ]; then
    open_item "Save as a new look"
    patient "=Save"; go "=Save" 5
    for i in $(seq 1 40); do
        adb logcat -d -s TextLab | grep -q "TextLab.*saved " && break
        settle 5
    done
    adb logcat -d -s TextLab | grep "saved " | tail -1 | tee -a "$OUT/real.txt"
    close_kbd; settle 5
    shot after_save
    open_item "Rename"
else
    open_item "Save as a new look"
fi

n="row0$ROW"
# no tap at all: the pop-up raises the keyboard itself, and a tap on a stale position closes it
for t in 1 2 3 4 5 6 7 8 9 10; do
    settle 4
    shot "${n}_t$t"
    echo "$n t$t $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1) pictures=$(made)" | tee -a "$OUT/real.txt"
    [ $(( $(date +%s) - T0 )) -gt 560 ] && break
done
dump "${n}_end"
echo "$n end box=$(box_point)" | tee -a "$OUT/real.txt"
finish
