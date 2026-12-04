# BOT-5, 12-04: Joybot's life in the chat on the cloud emulator (no AI key needed).
#  1. a flick: he tumbles in his own drawings (no card flip), sparks where he meets a wall, and settles facing you;
#  2. his rest: calm acts now and then, his book at 45 s, asleep at 3 minutes, counted from when he settled;
#  3. typing: out comes his notepad, his pencil moving as you type, then he looks up.
# Evidence: flick.mp4 and typing.mp4 (screen recordings), shots through his rest, and his own log lines
# (joybot_life.txt, tag JoybotLife: every act and drift with the second it came at).
. "$HERE_LIB/lib_app.sh"
through_intro
settle 3
adb logcat -c                                                   # his log from the chat opening on (his arrival too)
tap_text "Joybot" >/dev/null 2>&1 || tap 1020 105
settle 12                                                       # the chat opens and he flies in and lands
shot chat_open
dump chat_open
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "chat_actor")
[ -n "$xy" ] || { echo "RESULT no Joybot in the chat"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; exit 1; }
set -- $xy; JX=$1; JY=$2
echo "Joybot at $JX,$JY"

# A finger on him through the emulator's own touch screen. `input swipe` waits for the app to take each move, and this
# emulator draws a few frames a second, so the lift came long after the last move and read as 0 dp/s (a "poke", run
# 47371258698). sendevent reaches him as a finger, but its moves still come further apart than Android's 40 ms "the
# finger stopped" rule, so he is picked up and let go rather than thrown (run 47380155599). That still proves a lift and
# release leave his rest whole; the throw itself (tumble, sparks) is for a phone, its motion host-tested
# (run-joybot-play.sh).
flick_raw() {   # x0 y0 x1 y1 (screen px)
    local list dev mx my mp sw sh cmd i x y
    # Every multi-touch screen (the emulator has one per possible display); display 0's is virtio_input_multi_touch_1,
    # else the lowest-numbered one (run 47378302693 took event10, another display's, and nothing reached him).
    list=$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ {d=$4} /^ *name:/ {n=$2} /ABS_MT_POSITION_X/ {print d, n}')
    echo "touch screens:"; echo "$list" | sed 's/^/  /'
    dev=$(echo "$list" | awk '$2 ~ /multi_touch_1"$/ {print $1; exit}')
    [ -n "$dev" ] || dev=$(echo "$list" | awk '{s=$1; sub(/.*event/, "", s); print s, $1}' | sort -n | head -1 | awk '{print $2}')
    [ -n "$dev" ] || return 1
    mx=$(adb shell getevent -pl "$dev" | tr -d '\r' | grep ABS_MT_POSITION_X | sed 's/.*max \([0-9]*\).*/\1/')
    my=$(adb shell getevent -pl "$dev" | tr -d '\r' | grep ABS_MT_POSITION_Y | sed 's/.*max \([0-9]*\).*/\1/')
    # the size the app sees: the override when there is one (the phone profile), the last line wm prints
    sw=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: \([0-9]*\)x.*/\1/'); sh=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*x\([0-9]*\)$/\1/')
    mp=$(adb shell getevent -pl "$dev" | tr -d '\r' | grep ABS_MT_PRESSURE | sed 's/.*max \([0-9]*\).*/\1/')
    echo "touch screen $dev (0..$mx x 0..$my, pressure to ${mp:-none}) for ${sw}x${sh}"
    cmd="d=$dev; sendevent \$d 3 47 0; sendevent \$d 3 57 77"
    [ -n "$mp" ] && cmd="$cmd; sendevent \$d 3 58 $(( mp / 2 + 1 ))"     # no pressure on a pressure screen is a hover
    for i in 0 1 2 3 4 5 6 7 8; do
        x=$(( ($1 + ($3 - $1) * i / 8) * mx / sw )); y=$(( ($2 + ($4 - $2) * i / 8) * my / sh ))
        cmd="$cmd; sendevent \$d 3 53 $x; sendevent \$d 3 54 $y"
        [ $i -eq 0 ] && cmd="$cmd; sendevent \$d 1 330 1"
        cmd="$cmd; sendevent \$d 0 0 0"
    done
    adb shell "$cmd; sendevent \$d 3 57 -1; sendevent \$d 1 330 0; sendevent \$d 0 0 0"
}

# 1. The flick. A tap first (one of his actions; a finger on him also opens his tumble's drawings), then a fast swipe.
tap "$JX" "$JY"; settle 4
dump after_tap
adb shell screenrecord --time-limit 10 /sdcard/flick.mp4 & REC=$!
sleep 1.5
flick_raw "$JX" "$JY" $((JX + 520)) $((JY - 1000)) || swipe "$JX" "$JY" $((JX + 520)) $((JY - 1000)) 100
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
