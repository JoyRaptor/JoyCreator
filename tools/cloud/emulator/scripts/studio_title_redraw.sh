# How long after Undo is the screen drawn? Pictures 3 s after an Undo still showed the old screen (12-22). Nothing but pictures between.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-film '{"clips":[c("wide",4000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
sum() { md5sum "$(ls "$OUT"/*_$1.png | tail -1)" | cut -c1-8; }
state() { echo "$1 $(date +%H:%M:%S) $(adb shell dumpsys gfxinfo $PKG | grep -m1 'Total frames') $(adb shell cat /proc/loadavg)"; adb shell top -b -n1 -m6 | tail -6; }
open_studio TEST-film; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
for i in 1 2 3 4; do has tool_text_icon && break; swipe 918 2120 300 2120 300; settle 2; done
tap_text tool_text_icon >/dev/null 2>&1; settle 5; key 4; settle 2; tap 1033 38; settle 12
# by hand-measured places only from here: a screen reading of its own changes what is drawn
for way in undo redo undo2; do
    X=452; Y=1661; [ $way = redo ] && { X=628; Y=1745; }   # with the title's lane gone the buttons sit lower
    shot ${way}_before; state "$way before"
    adb logcat -c; adb shell input tap $X $Y
    for n in 1 2 3 4 5 6; do shot ${way}_$n; echo "$way picture $n $(date +%H:%M:%S.%N | cut -c1-12)"; settle 1; done
    state "$way after"
    adb logcat -d -v threadtime | grep -E "Undone|Redone|Skipped|Davey|Choreographer|BASELINE" | cut -c1-170
    for n in 1 2 3 4 5 6; do [ "$(sum ${way}_$n)" != "$(sum ${way}_before)" ] && break; done
    [ "$(sum ${way}_$n)" != "$(sum ${way}_before)" ] && r=1 || r=0; yes_no "$way: drawn by picture $n" $r
    settle 3
done
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
