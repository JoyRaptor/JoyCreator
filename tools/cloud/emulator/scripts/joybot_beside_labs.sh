# TAB-1 K7b, the GPU rooms (VisLab, TextLab; the rest: joybot_beside_rooms). Their software GPU can starve or kill the
# emulator, so they run on their own: Joybot's chat stands INSIDE SpriteLab, VisLab, TextLab, the lobby and the Library on a wide
# window, so the room beside it stays touchable and his changes land in it live. No model runs in the cloud: his writes
# come from the debug build's JoybotWriteProbe (a broadcast, so nothing covers the room), through his real storage
# and tool paths. Run on phone and tablet: sideways for each room; upright too on the tablet. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 6; }
# (adb shell runs the line through the device's shell: values with spaces or quotes go in single quotes inside)
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
probe_log() { adb logcat -d -s JoybotProbe:I | grep PROBE | tail -n "${1:-3}"; }
start_room() {   # start_room <activity> [extras...]: rooted shell first (the rooms are not exported), then plain
    local act="$1"; shift
    adb shell su 0 am start -n "$PKG/$act" "$@" >/dev/null 2>&1 || adb shell am start -n "$PKG/$act" "$@" >/dev/null 2>&1
    settle 10
}
# These rooms draw all the time, so uiautomator never gets a still screen to read (its dumps time out or go stale).
# Everything here goes through the debug probe instead: do=watch remembers the screen in front, do=joybot presses his
# button as a finger would, do=state logs the room in front, whether the chat stands inside it and where.
state() { probe --es do state; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | sed 's/.*PROBE /== '"$1"': /'; }
shape() { adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | python3 -c "
import re, sys
m = re.search(r'window=(\d+)x(\d+)', sys.stdin.read())
print('unknown' if not m else ('wide' if int(m.group(1)) > int(m.group(2)) else 'tall'))"; }
go_wide() { turn 1; state turn >/dev/null; [ "$(shape)" = wide ] || { turn 0; state turn >/dev/null; }; echo "shape now: $(shape)"; }
chat_in_room() { adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | grep -q "chatInRoom=true"; }
press_joybot() { probe --es do joybot; settle 8; adb logcat -d -s JoybotProbe:I | grep "PROBE joybot" | tail -1; }

through_intro
settle 3
adb shell settings put system accelerometer_rotation 0
adb logcat -c
probe --es do watch

echo "######## VisLab: the look keeps playing; his changes land in the open look"
start_room com.fadcam.vislab.room.VisLabActivity
go_wide; settle 6
shot vislab_wide; state vislab_wide
press_joybot
shot vislab_chat_open; state vislab_chat_open
chat_in_room && echo "RESULT vislab chat inside the room: yes" || echo "RESULT vislab chat inside the room: no"
probe --es do tool --es tool vislab_looks --es args "'{}'"
probe_log 1
LOOK=$(adb logcat -d -s JoybotProbe:I | grep "vislab_looks" | tail -1 | python3 -c "
import re, sys
s = sys.stdin.buffer.read().decode('utf-8', 'replace')
m = re.findall(r'• “[^”]*” \(([^)]+)\)', s)   # a look not on screen: its id
print(m[0] if m else '')")
echo "look to pick: $LOOK"
probe --es do tool --es tool vislab_pick_look --es args "'{\"look\":\"$LOOK\"}'" --es request v1
settle 4; probe_log 1
shot vislab_after_pick; state vislab_after_pick
echo "== a fling on the look beside the chat: the next look (the room's own gesture)"
swipe 500 500 150 500 250; settle 4
shot vislab_after_fling; state vislab_after_fling
key KEYCODE_BACK; settle 6
state vislab_after_back
chat_in_room && echo "RESULT vislab Back closed the chat first: no" || echo "RESULT vislab Back closed the chat first: yes"
shot vislab_after_back
key KEYCODE_BACK; settle 4
adb shell am force-stop "$PKG"; settle 3

echo "######## TextLab (always upright: a panel on a tablet, its own screen on a phone)"
probe --es do watch
start_room cc.joycreator.textlab.TextLabActivity
shot textlab; state textlab
press_joybot
shot textlab_chat_open; state textlab_chat_open
chat_in_room && echo "RESULT textlab chat inside the room: yes" || echo "RESULT textlab chat inside the room: no (its own screen)"
probe --es do tool --es tool textlab_looks --es args "'{}'"
probe_log 1
TLOOK=$(adb logcat -d -s JoybotProbe:I | grep "textlab_looks" | tail -1 | python3 -c "
import re, sys
s = sys.stdin.buffer.read().decode('utf-8', 'replace'); m = re.search(r'looks: (.*?)\.', s)
names = [x.strip() for x in m.group(1).split(',') if chr(39) not in x] if m else []   # no quote: it goes through adb's shell
print(names[1] if len(names) > 1 else (names[0] if names else ''))")
echo "look to pick: $TLOOK"
probe --es do tool --es tool textlab_pick_look --es args "'{\"look\":\"$TLOOK\"}'" --es request t1
settle 4; probe_log 1
shot textlab_after_pick; state textlab_after_pick
key KEYCODE_BACK; settle 6
state textlab_after_back
shot textlab_after_back
adb shell am force-stop "$PKG"; settle 3

adb shell settings put system user_rotation 0
adb logcat -d -s JoybotProbe:I ChatArrival:I AndroidRuntime:E | tail -60
echo "script done"
