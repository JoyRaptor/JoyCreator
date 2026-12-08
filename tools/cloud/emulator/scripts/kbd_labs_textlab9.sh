# TextLab rows 86 and 87 on a cheap look (Paper Cut), watched for minutes with no tap, so the slow emulator has
# time to paint the pop-up and the keyboard in one picture. ROW = 86 | 87. For 87 a look of one's own is put in the
# folder first (as the Library would open it), so that More offers Rename.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
ROW="${ROW:-86}"
T0=$(date +%s)
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"
settle 3
adb shell wm size 540x1110; adb shell wm density 158; settle 8
patient() { local i; for i in $(seq 1 12); do has "$1" && return 0; settle 5; done; return 1; }

adb shell am force-stop "$PKG"; settle 2
if [ "$ROW" = 87 ]; then
    sed 's/"name": *"[^"]*"/"name": "Mine"/; s/"id": *"[^"]*"/"id": "mine"/' \
        "$HERE_LIB/../../../app/src/main/assets/textlab/looks/paper-cut.text.json" > /tmp/Mine.text.json
    adb shell mkdir -p /sdcard/Documents/JoyCreatorTest/Supplies/Looks
    adb push /tmp/Mine.text.json /sdcard/Documents/JoyCreatorTest/Supplies/Looks/Mine.text.json >/dev/null
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" --es lookFile Supplies/Looks/Mine.text.json >/dev/null
else
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" --es lookId paper-cut >/dev/null
fi
settle 30
tap 270 200; settle 3
shot room
patient "More:" && go "More:" 5
if [ "$ROW" = 87 ]; then item="Rename"; else item="Save as a new look"; fi
patient "$item" && go "$item" 3

n="row0$ROW"
for t in $(seq 1 12); do
    settle 20
    shot "${n}_t$t"
    echo "$n t$t $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1) at $(( $(date +%s) - T0 )) s" | tee -a "$OUT/real.txt"
    [ $(( $(date +%s) - T0 )) -gt 520 ] && break
done
dump "${n}_end"
echo "$n end box=$(box_point)" | tee -a "$OUT/real.txt"
finish
