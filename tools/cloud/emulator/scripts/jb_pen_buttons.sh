# PenButtonBench (W1-P030, W1-P031): the pen's side button and remote button. The bench sends the hovering pen itself (a
# shell cannot); the remote's keys are pressed here, through Android, whenever the bench asks for one.
adb logcat -G 4M; adb logcat -c
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench penbuttons --el jb_start_ms 8000 >/dev/null
SENT=0
for i in $(seq 1 420); do
    sleep 1
    adb logcat -d -s JoyBrushPerf:I > /tmp/pen.txt
    ASKED=$(grep -c "penkey \|penlong " /tmp/pen.txt)
    if [ "$ASKED" -gt "$SENT" ]; then
        SENT=$ASKED
        LINE=$(grep "penkey \|penlong " /tmp/pen.txt | tail -1 | tr -d '\r'); CODE=${LINE##* }
        case "$LINE" in *penlong*) adb shell input keyevent --longpress "$CODE";; *) adb shell input keyevent "$CODE";; esac
        echo "pressed: ${LINE##*: }"
    fi
    grep -q "penbuttons TOTAL" /tmp/pen.txt && break
    [ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" != 0 ] && break
done
adb logcat -d -s JoyBrushPerf:I JoyBrushPenTrick:V AndroidRuntime:E > "$OUT/bench_log.txt"
shot pen_buttons_end
grep '"penbutton"\|penbuttons TOTAL\|FATAL' "$OUT/bench_log.txt"
grep -q "penbuttons TOTAL failed=0" "$OUT/bench_log.txt"
