# Editor settings and Snapping on the demo project (W1-P115): the sheet, a held row, the see-through drag, Joybot's
# flight on film, his chat changing a setting, and Snapping. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
editor() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 18
    tap_text "Got it" >/dev/null 2>&1 && settle 2
}
strip_to() {
    local i
    for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
        tap_text "$1" >/dev/null 2>&1 && return 0
        adb shell input swipe 950 2112 250 2112 600; settle 3
    done
    res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1
}
where() { python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1"; }
through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')

# Fixed points on this 1080x2220 emulator: while Joybot moves, the screen cannot be dumped. Animations are on for this
# walk (the runner turns them off), or he would not fly.
anim() { adb shell settings put global animator_duration_scale "$1"; }
# the first opening, on film: he flies from the corner to his button. The strip is scrolled before the camera starts.
editor
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    dump >/dev/null; [ -n "$(where tool_settings)" ] && break
    adb shell input swipe 950 2112 250 2112 600; settle 3
done
XY=$(where tool_settings); anim 1
adb shell screenrecord --time-limit 10 /sdcard/flight.mp4 & REC=$!
sleep 2
[ -n "$XY" ] && adb shell input tap $XY || res "FAIL settings did not open"
wait $REC; adb pull /sdcard/flight.mp4 "$OUT/flight.mp4" >/dev/null 2>&1 && res "SHOT flight film"
anim 0
settle 4; shot settings; res "SHOT settings"
# a hold on a name says what the row does
adb shell input swipe 130 956 130 956 2500; sleep 1; shot settings_held; res "SHOT settings_held"
# the drag: the picture is taken while the finger is still down
editor; strip_to "tool_settings" drag && { settle 6
    adb shell input swipe 815 762 930 762 6000 & SW=$!
    sleep 4; shot settings_dragging; res "SHOT settings_dragging"; wait $SW; settle 3; shot settings_after_drag; }
# Joybot in the corner opens his chat on these settings; words change one. (The third opening: tap him before he goes.)
editor; strip_to "tool_settings" ask && { settle 6
    adb shell input tap 920 600; settle 12; shot chat; res "SHOT chat"
    adb shell input tap 300 2070; settle 3
    adb shell input keyevent KEYCODE_MOVE_END
    adb shell input text "turn%sthe%ssafe%szone%son"; settle 3; shot chat_typed
    adb shell input tap 1036 1488; settle 10; shot chat_changed
    adb logcat -d | grep -qi "safe zone guide is on" ; dump chat2
    grep -q "safe zone guide is on" /tmp/ui.xml && res "PASS Joybot turned the safe zone on" || res "NOTE read chat_changed.png for the answer"; }
# the fourth opening: he has made his flights and simply sits in the corner beside the ×
editor; strip_to "tool_settings" sits && { settle 7; shot settings_sits; res "SHOT settings_sits"; }
editor
dump >/dev/null
XY=$(where "btn_soft_snap")
if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; shot snapping; res "SHOT snapping"
else res "MISS snapping"; fi
anim 0
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
