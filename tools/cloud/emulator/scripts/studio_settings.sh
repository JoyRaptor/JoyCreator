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

# the first opening, on film: he flies from the corner to his button. The strip is scrolled before the camera starts.
editor
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    dump >/dev/null; [ -n "$(where tool_settings)" ] && break
    adb shell input swipe 950 2112 250 2112 600; settle 3
done
adb shell screenrecord --time-limit 9 /sdcard/flight.mp4 & REC=$!
sleep 2
XY=$(where tool_settings); [ -n "$XY" ] && adb shell input tap $XY || res "FAIL settings did not open"
wait $REC; adb pull /sdcard/flight.mp4 "$OUT/flight.mp4" >/dev/null 2>&1 && res "SHOT flight film"
settle 4; shot settings; dump settings; res "SHOT settings"
for name in "Drawer see-through" "Drawers on wide screens" "Tall column" "Left-hand" "Second drawer" "safe zone" "Waveform" \
        "length change" "deleted" "overlap" "transcribe" "A/V" "self-contained"; do
    grep -qi "$name" /tmp/ui.xml || res "NOTE settings does not show '$name'"
done
# a hold says what a row does
XY=$(where "Tall column")
[ -n "$XY" ] && { adb shell input swipe $XY $XY 900; sleep 1; shot settings_held; res "SHOT settings_held"; }
# the drag: the picture is taken while the finger is still down
editor; strip_to "tool_settings" drag && { settle 5; dump drag >/dev/null
    XY=$(where "Drawer see-through")
    S=$(python3 - <<'EOF'
import re
x = open('/tmp/ui.xml', encoding='utf-8').read()
for n in re.findall(r'<node [^>]*>', x):
    if 'SeekBar' in n:
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        print(a + 30, (b + d) // 2, c - 30)
        break
EOF
)
    if [ -n "$S" ]; then set -- $S
        adb shell input swipe $1 $2 $3 $2 6000 & SW=$!
        sleep 4; shot settings_dragging; res "SHOT settings_dragging"; wait $SW; settle 3; shot settings_after_drag
    else res "MISS slider"; fi; }
# Joybot in the corner opens his chat on these settings; words change one
editor; strip_to "tool_settings" ask && { settle 6
    tap_text "Ask Joybot about these settings" >/dev/null 2>&1 && { settle 12; shot chat; dump chat; res "SHOT chat"
        XY=$(where "Editor settings:"); [ -n "$XY" ] && { adb shell input tap $XY; settle 2; }
        adb shell input keyevent KEYCODE_MOVE_END
        adb shell input text "turn%sthe%ssafe%szone%son"; settle 3; shot chat_typed
        tap_text "Send" >/dev/null 2>&1 || adb shell input keyevent 66; settle 8
        dump chat2; grep -q "safe zone guide is on" /tmp/ui.xml || { tap_text "Send" >/dev/null 2>&1; settle 8; dump chat2; }
        shot chat_changed
        grep -q "safe zone guide is on" /tmp/ui.xml && res "PASS Joybot turned the safe zone on" || res "FAIL no answer about the safe zone"
        tap_text "Undo" >/dev/null 2>&1 && { settle 4; shot chat_undone; res "SHOT chat_undone"; }
    } || res "MISS joybot seat"; }
editor
dump >/dev/null
XY=$(where "btn_soft_snap")
if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; shot snapping; res "SHOT snapping"
else res "MISS snapping"; fi
# the fourth opening: he has made his flights and simply sits in the corner beside the ×
editor; strip_to "tool_settings" sits && { settle 7; shot settings_sits; res "SHOT settings_sits"; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
