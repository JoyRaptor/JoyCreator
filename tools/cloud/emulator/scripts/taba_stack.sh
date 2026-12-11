# TAB-a: on an upright tablet VisLab's editor drawer and Joybot's chat both come along the bottom; the drawer must
# stack above the chat, not lie under it. Half pixels, same dp, look held still (as vislab_wide: a moving look killed
# the tablet emulator). Places come from the debug build's JoybotWriteProbe: the chat's box from "state", the drawer
# (KnobPanel) from "views". Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 8; }
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# (adb shell runs the line through the device's shell: labels with spaces go in single quotes inside)
press() { probe --es do press --es label "'$1'"; adb logcat -d -s JoybotProbe:I | grep "PROBE press" | tail -1 | sed 's/.*PROBE /== /'; settle "${2:-3}"; }
state() { probe --es do state; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | sed "s/.*PROBE /== $1: /"; }
shape() { probe --es do state >/dev/null; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | python3 -c "
import re, sys
m = re.search(r'window=(\d+)x(\d+)', sys.stdin.read())
print('unknown' if not m else ('wide' if int(m.group(1)) > int(m.group(2)) else 'tall'))"; }
go() { turn 0; [ "$(shape)" = "$1" ] || turn 1; echo "shape now: $(shape)"; }
# look <name>: a picture, and where everything in the room is
look() {
    shot "$1"
    echo "-- views $1"
    adb logcat -c
    probe --es do views
    adb logcat -d -s JoybotProbe:I | grep "PROBE view" | sed 's/.*PROBE view /   /'
}


through_intro
settle 3
read -r W H < <(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //; s/x/ /')
D=$(adb shell wm density | tail -1 | tr -d '\r' | sed 's/.*: //')
adb shell wm size "$((W / 2))x$((H / 2))"
adb shell wm density "$((D / 2))"
ORIG_ROT=$(adb shell settings get system user_rotation | tr -d '\r')
trap 'adb shell settings put system user_rotation "${ORIG_ROT:-0}"; adb shell wm size reset; adb shell wm density reset' EXIT
adb shell settings put system accelerometer_rotation 0
turn 0
probe --es do watch
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --ez vislab_still true
settle 20
go tall
settle 4
state opened
press "Open the editor" 5
look tall_editor
press "Joybot" 8
state tall_chat
adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 > /tmp/state.txt   # before look: it clears the log
look tall_editor_chat
adb logcat -d -s JoybotProbe:I | grep "PROBE view" > /tmp/views.txt
python3 - /tmp/state.txt /tmp/views.txt <<'PY'
import re, sys
st = open(sys.argv[1]).read()
views = open(sys.argv[2]).read()
w = re.search(r"window=(\d+)x(\d+)", st)
c = re.search(r"panel=\[(\d+),(\d+),(\d+),(\d+)\]", st)
k = None
for line in views.splitlines():
    m = re.search(r"KnobPanel \[(-?\d+),(-?\d+),(-?\d+),(-?\d+)\]", line)
    if m: k = tuple(map(int, m.groups()))
if not w or not c or not k:
    print("VERDICT FAIL setup: window %s chat %s drawer %s" % (bool(w), c and c.group(0), k)); sys.exit(0)
W, H = int(w.group(1)), int(w.group(2))
chat = tuple(map(int, c.groups()))
print("INFO window %dx%d chat %s drawer %s" % (W, H, chat, k))
if W > H:
    print("VERDICT FAIL setup: the window is not upright"); sys.exit(0)
if chat[1] < H // 3:
    print("INFO the chat is not along the bottom here (%s): nothing to stack" % (chat,)); sys.exit(0)
under = k[3] > chat[1] + 2 and k[1] < chat[3] and k[0] < chat[2] and chat[0] < k[2]
print("VERDICT %s stack: drawer %d..%d, chat from %d" % ("FAIL" if under else "PASS", k[1], k[3], chat[1]) + (" (the drawer runs under the chat)" if under else " (the drawer ends at or above the chat)"))
print("VERDICT %s height: the drawer is %d px tall" % ("PASS" if k[3] - k[1] >= 120 else "FAIL", k[3] - k[1]))
PY
key KEYCODE_BACK; settle 5
look tall_chat_closed
echo "script done"
