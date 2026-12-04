# BOT-5, 12-04: Joybot's life in the chat on the cloud emulator (no AI key needed).
#  1. a flick: he tumbles in his own drawings (no card flip), sparks where he meets a wall, and settles facing you;
#  2. his rest: calm acts now and then, his book at 45 s, asleep at 3 minutes, counted from when he settled;
#  3. typing: out comes his notepad, his pencil moving as you type, then he looks up.
# Evidence: flick.mp4 and typing.mp4 (screen recordings), shots through his rest, and his own log lines
# (joybot_life.txt, tag JoybotLife: every act and drift with the second it came at).
. "$HERE_LIB/lib_app.sh"
through_intro
settle 3
tap_text "Joybot" >/dev/null 2>&1 || tap 1020 105
settle 12                                                       # the chat opens and he flies in and lands
shot chat_open
dump chat_open
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "chat_actor")
[ -n "$xy" ] || { echo "RESULT no Joybot in the chat"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; exit 1; }
set -- $xy; JX=$1; JY=$2
echo "Joybot at $JX,$JY"
adb logcat -c

# 1. The flick. A tap first (one of his actions; a finger on him also opens his tumble's drawings), then a fast swipe.
tap "$JX" "$JY"; settle 4
dump after_tap
adb shell screenrecord --time-limit 10 /sdcard/flick.mp4 & REC=$!
sleep 1.5
swipe "$JX" "$JY" $((JX + 520)) $((JY - 1000)) 100
sleep 10; wait $REC 2>/dev/null
adb pull /sdcard/flick.mp4 "$OUT/flick.mp4" >/dev/null 2>&1 && echo "recording flick.mp4 ($(stat -c %s "$OUT/flick.mp4") bytes)"
shot after_flick

# 2. His rest: nobody touches him for 220 s. A shot every 20 s; his log says what he did and when.
settle 3
for k in $(seq 1 11); do sleep 20; shot "rest_$((k * 20))s"; done
adb logcat -d -s JoybotLife:V > "$OUT/joybot_life_rest.txt" 2>/dev/null
cat "$OUT/joybot_life_rest.txt"

# 3. Typing (he wakes for it: a tap first).
tap "$JX" "$JY"; settle 4
tap_text "Ask anything" >/dev/null 2>&1; settle 3
adb shell screenrecord --time-limit 20 /sdcard/typing.mp4 & REC=$!
sleep 1.5
for w in make the intro a little shorter; do
    for c in $(echo "$w" | fold -w1); do adb shell input text "$c"; done
    adb shell input keyevent 62
done
sleep 9; wait $REC 2>/dev/null
adb pull /sdcard/typing.mp4 "$OUT/typing.mp4" >/dev/null 2>&1 && echo "recording typing.mp4 ($(stat -c %s "$OUT/typing.mp4") bytes)"
shot after_typing

adb logcat -d -s JoybotLife:V > "$OUT/joybot_life.txt" 2>/dev/null
echo "=== his log"; cat "$OUT/joybot_life.txt"
adb logcat -d -b crash > "$OUT/crash_buffer.txt" 2>/dev/null
grep -q "FATAL EXCEPTION" "$OUT/crash_buffer.txt" && { echo "RESULT crash"; head -40 "$OUT/crash_buffer.txt"; exit 1; }
echo "script done"
