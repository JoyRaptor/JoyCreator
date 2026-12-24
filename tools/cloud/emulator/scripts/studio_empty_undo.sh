# An empty project: a title added, its drawer closed, one Undo. When does each reach the screen? (12-22: the reader
# said closed and undone while the picture still showed the open drawer, ten seconds after the last look stopped.)
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-empty '{}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
# below the status bar and above the message's place, so only Studio's own window counts
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
sum() { python3 -c "import sys,hashlib; from PIL import Image; i=Image.open(sys.argv[1]).convert('RGB'); w,h=i.size; print(hashlib.md5(i.crop((0,int(h*.02),w,int(h*.88))).tobytes()).hexdigest()[:8])" "$(ls "$OUT"/*_$1.png | tail -1)"; }
frames() { adb shell dumpsys gfxinfo $PKG | grep -m1 "Total frames" | tr -dc 0-9; }
# watch <name> <limit>: a picture every second until it differs from <name>_before; nothing else touches the screen
watch() {
    local n t0; t0=$(date +%s)
    for n in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25; do
        shot $1_$n; echo "$1 picture $n at $(( $(date +%s) - t0 )) s, frames $(frames)"
        [ "$(sum $1_$n)" != "$(sum $1_before)" ] && break; settle 1
    done
    T=$(( $(date +%s) - t0 )); [ $T -le $2 ] && r=1 || r=0; yes_no "$1: on screen after about $T s ($2 allowed)" $r
}
open_studio TEST-empty; tap_text tool_text >/dev/null 2>&1; settle 4
for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
for round in cold again; do
    key 4; settle 2; shot close-${round}_before; adb logcat -c; tap 1033 38; watch close-$round 8
    PID=$(adb shell pidof $PKG | tr -d '\r'); adb shell top -b -n1 -H -p $PID | sed -n 5,12p
    settle 5
    [ $T -gt 8 ] && {   # it stands still: who waits for whom
        adb root >/dev/null 2>&1; settle 3; adb shell debuggerd -b $PID > "$OUT/native_$round.txt"; adb shell kill -3 $PID; settle 4
        adb shell "cat /data/anr/* 2>/dev/null" > "$OUT/stacks_$round.txt"
        adb shell dumpsys SurfaceFlinger > "$OUT/sf_$round.txt"; adb shell dumpsys window windows > "$OUT/windows_$round.txt"
    }
    shot undo-${round}_before; adb shell input tap 452 1661; watch undo-$round 8
    adb logcat -d -v time | grep -E "TextLab|Undone|Recorded|Skipped|Davey" | cut -c1-150
    # the second round: is it only the first title of a new phone?
    [ $round = cold ] && { settle 5; tap_text tool_text >/dev/null 2>&1; settle 6; }
done
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
