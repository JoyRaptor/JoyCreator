# BOT2-m (12-23): Joybot when things go wrong in the MIDDLE of a job, on a film with three clips. After every trouble he
# must say plainly what he did or didn't do, one Undo must take back whatever was done, and nothing he says may show an
# error number or a key. (joybot_edges.sh covers trouble before anything was done.) See help_doit_lib.sh, pretend_ai.py.
. "$HERE_LIB/scripts/help_doit_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/help_doit_lib.sh"

film() { ask "$1" STUDIO --es chat_project "$PID_KBD"; }
open_film() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybot-chat --es chat_room STUDIO --es chat_project "$PID_KBD" >/dev/null; settle 7; }
speed() { adb exec-out run-as "$PKG" cat "$P/project.json" 2>/dev/null | python3 -c 'import json,sys; print([c.get("speedMultiplier",1.0) for c in json.load(sys.stdin)["timeline"]["clips"]])' 2>/dev/null; }
until_speed() { local i; for i in $(seq 1 "$2"); do [ "$(speed)" = "$1" ] && return 0; sleep 1; done; return 1; }
heard() { adb logcat -d -s JoybotSay:I JoybotDone:I 2>/dev/null | tr -d '\r'; }   # everything he said since the last ask
INSIDES='sk-or|Exception|HTTP|[Ee]rror [0-9]{3}|set_clip_speed|\bNaN\b|\{"'
clean() {   # clean <name>: no code, key, exception or tool name in anything he said, nor on the screen
    vdump; { heard; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml; } > "$OUT/heard_$1.txt"
    ! grep -aqE "$INSIDES" "$OUT/heard_$1.txt"
    ok $? "$1: no code, key or insides shown" "$(grep -aoE ".{0,20}($INSIDES).{0,20}" "$OUT/heard_$1.txt" | head -2)"
}
shows() { vdump; [ "$(grep -o "text=\"[^\"]*$1" /tmp/ui.xml | wc -l)" -ge 1 ]; }   # the whole text; says() reads a short one
leave() { local i; for i in 1 2 3; do key KEYCODE_BACK; settle 2; in_front "faditor.ai" || return 0; done; }
PLAIN="[1.0, 1.0, 1.0]"; FAST="[2.0, 1.0, 1.0]"
undone() { press "Undo"; until_speed "$PLAIN" 15; ok $? "$1: one Undo put it back" "$(speed)"; }
CHANGE='{"calls": [{"name": "set_clip_speed", "args": {"clipId": "doit-a", "speed": 2}}]}'
fresh() { use three; adb logcat -c; }
point_at "$LOCAL_AI"

# 1. One change made, then the key is refused, quoting the key
fresh; serve refused <<J
[$CHANGE, {"status": 401, "type": "application/json", "body": "{\"error\":{\"message\":\"Incorrect API key provided: sk-or-v1-abcdef0123456789\",\"code\":401}}"}]
J
film "make the first clip twice as fast"; T="$(said 45)"; shot refused
echo "$T" | grep -qi "already made one change" && echo "$T" | grep -qi "key"; ok $? "refused halfway: says why, and what is already done" "$T"
[ "$(speed)" = "$FAST" ]; ok $? "refused halfway: the change he says he made is there" "$(speed)"
clean refused; undone refused

# 2. Something impossible: refused, nothing changed, and he gives up instead of trying for ever
fresh; BAD='{"calls": [{"name": "set_clip_speed", "args": {"clipId": "doit-a", "speed": "NaN"}}]}'
serve impossible <<J
[$BAD, $BAD, $BAD, $BAD, $BAD, $BAD, {"text": "Done!"}]
J
film "make the first clip infinitely fast"; T="$(said 45)"; shot impossible
echo "$T" | grep -qi "nothing was changed\|nothing changed"; ok $? "impossible: says nothing was changed" "$T"
[ "$(ls "$W" | grep -c req_)" -le 4 ]; ok $? "impossible: gave up after three goes" "$(ls "$W" | grep -c req_)"
[ "$(speed)" = "$PLAIN" ]; ok $? "impossible: the film is as it was" "$(speed)"; clean impossible

# 3. Stopped halfway
fresh; serve stopped <<J
[$CHANGE, {"holdFor": "go", "text": "Late."}]
J
film "make the first clip twice as fast"; wait_file "$W/go.waiting" 60; settle 2; press "Stop"; settle 1; touch "$W/go"; settle 6; shot stopped
heard | grep -aqi "Stopped\. .*already made one change"; ok $? "stopped: says what was already done" "$(heard | tail -2)"
clean stopped; undone stopped

# 4. The chat closed mid-job; the answer waits for the film's own chat, not the lobby's
fresh; serve closed <<J
[$CHANGE, {"holdFor": "go", "text": "The first clip is twice as fast now."}]
J
film "make the first clip twice as fast"; wait_file "$W/go.waiting" 60; settle 2; leave; touch "$W/go"; settle 6
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybot-chat --es chat_room LOBBY >/dev/null; settle 6; shot closed_lobby
! shows "twice as fast now"; ok $? "closed: the lobby's chat doesn't get the film's answer"
leave; open_film; shot closed_back
shows "While you were away I finished" && shows "twice as fast now"; ok $? "closed: the answer was waiting in the film's chat"
[ "$(says "Thinking…")" = 0 ]; ok $? "closed: no empty Thinking left behind"; undone closed

# 5. The phone turned, and then the whole screen made anew (light to dark), while he answers
fresh; serve turned <<J
[$CHANGE, {"holdFor": "go", "text": "The first clip plays at double speed."}]
J
film "make the first clip twice as fast"; wait_file "$W/go.waiting" 60; settle 2
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 5; shot turned_sideways
adb shell settings put system user_rotation 0; settle 4; adb shell cmd uimode night no >/dev/null; settle 3; adb shell cmd uimode night yes >/dev/null; settle 5
shot turned_waiting; touch "$W/go"; settle 7; shot turned_done
shows "plays at double speed" && [ "$(grep -o "text=\"[^\"]*plays at double speed" /tmp/ui.xml | wc -l)" = 1 ]; ok $? "turned: the answer is there once"
[ "$(says "Thinking…")" = 0 ] && [ "$(says "Still working on")" = 0 ]; ok $? "turned: nothing still says he is working"
undone turned

# 6. The phone closes the app halfway through: what was done can still be undone
fresh; serve killed <<J
[$CHANGE, {"holdFor": "go", "text": "Late."}, {"text": "All done."}]
J
film "make the first clip twice as fast"; wait_file "$W/go.waiting" 60; settle 3
adb shell am force-stop "$PKG"; settle 2; touch "$W/go"; open_film; shot killed_back
[ "$(says "Carry on")" != 0 ]; ok $? "killed: offers to carry on"; undone killed

# 7. Two at once: the second is told what it waits for, and both get done
fresh; serve two <<J
[{"holdFor": "go", "text": "The film is three clips long."}, {"text": "Hello from the lobby."}]
J
film "describe my film"; wait_file "$W/go.waiting" 60; settle 1; leave
ask "tell me something nice about rain" LOBBY; settle 6; shot two_waiting
[ "$(says "finishing")" != 0 ]; ok $? "two: the second is told what comes first"
touch "$W/go"; T="$(said 40)"; settle 3; shot two_done
[ "$(says "Hello from the lobby")" != 0 ]; ok $? "two: the second got its own answer" "$T"
open_film; shot two_back; shows "While you were away I finished" && shows "three clips long"; ok $? "two: the first answer waited in its own chat"

# 8. No internet at all, asked for a change
point_at "https://ai.example.com/v1"; fresh; adb shell svc wifi disable; adb shell svc data disable; settle 6
film "make the first clip twice as fast please my friend"; T="$(said 25)"; settle 2; shot offline
T="$T $(heard | tail -3)"; echo "$T" | grep -qi "online\|internet" && echo "$T" | grep -qi "nothing was changed"; ok $? "offline: says so, and that nothing was changed" "$T"
[ "$(speed)" = "$PLAIN" ]; ok $? "offline: the film is as it was"; clean offline
adb shell svc wifi enable; adb shell svc data enable

finish
