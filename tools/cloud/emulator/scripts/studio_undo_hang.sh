# After Undo of a new title Studio kept one core busy, drew nothing and took no taps (12-22). What is it doing?
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-film '{"clips":[c("wide",4000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
sum() { md5sum "$(ls "$OUT"/*_$1.png | tail -1)" | cut -c1-8; }
open_studio TEST-film; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
for i in 1 2 3 4; do has tool_text_icon && break; swipe 918 2120 300 2120 300; settle 2; done
tap_text tool_text_icon >/dev/null 2>&1; settle 5; key 4; settle 2; adb logcat -c; CLOSE=$(adb shell date +%s.%N | cut -c1-14); tap 1033 38; settle 12
shot closed
adb logcat -d -v epoch -s TextLab:* | grep preview | tail; echo "drawer closed at $CLOSE"
END=$(adb logcat -d -v epoch -s TextLab:* | grep preview | tail -1 | awk '{print $1}'); echo "the last look ended at ${END:-none}"
[ -z "$END" ] || awk -v a="$END" -v b="$CLOSE" 'BEGIN{exit !(a-b<=2)}' && r=1 || r=0; yes_no "drawing stops at once when the drawer closes (2 s allowed on the emulator, tap included)" $r
PID=$(adb shell pidof $PKG | tr -d '\r')
echo "idle threads:"; adb shell top -b -n1 -H -p $PID | head -12
adb logcat -c; adb shell input tap 452 1661; settle 6; shot undone
[ "$(sum undone)" != "$(sum closed)" ] && r=1 || r=0; yes_no "Undo of a title is drawn within 6 s" $r
echo "busy threads:"; adb shell top -b -n1 -H -p $PID | head -14
adb shell am profile start --sampling 1000 $PID /data/local/tmp/TEST_hang.trace; settle 6; adb shell am profile stop $PID; settle 5
adb pull /data/local/tmp/TEST_hang.trace "$OUT/hang.trace"; ls -la "$OUT"/hang.trace
adb root >/dev/null 2>&1; settle 3; adb shell kill -3 $PID; settle 4
adb shell "cat /data/anr/* 2>/dev/null" > "$OUT/stacks.txt"; ls -la "$OUT/stacks.txt"; grep -A45 '^"main"' "$OUT/stacks.txt" | head -60
# closing the drawer stops the drawing within a second: the stopped look says so, and no look finishes after it
adb logcat -d -v epoch -s TextLab:* UndoManager:* | grep -E "preview|Undone" | tail -20
late=$(adb logcat -d -s TextLab:* | grep -c "made in"); echo "looks finished after the drawer closed: $late"
[ "$late" = 0 ] && r=1 || r=0; yes_no "no look is drawn once the drawer is closed" $r
# the pictures must still come while the drawer is open
for i in 1 2 3 4; do swipe 200 2120 1000 2120 300; settle 1; done   # back to the start of the strip
adb logcat -c; for i in 1 2 3 4; do has tool_text_icon && break; swipe 918 2120 300 2120 300; settle 2; done
tap_text tool_text_icon >/dev/null 2>&1; settle 90; shot looks_open
adb logcat -d -s TextLab:* | grep -E "preview" | tail -20
n=$(adb logcat -d -s TextLab:* | grep -c "made in"); echo "looks drawn with the drawer open: $n"; [ "$n" -ge 1 ] && r=1 || r=0; yes_no "looks are drawn while the drawer is open" $r
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
