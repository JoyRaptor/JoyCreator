# TAB-1 K7b, the GPU rooms (VisLab, TextLab; the rest: joybot_beside_rooms). Their software GPU can starve or kill the
# emulator, so they run on their own:: Joybot's chat stands INSIDE SpriteLab, VisLab, TextLab, the lobby and the Library on a wide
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
# facts <name> [needle]: the screen in front, whether the chat is open (and where), and what matches the needle
facts() {
    dump "$1"
    echo "== $1"
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
    python3 - "${2:-}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
t = ET.parse("/tmp/ui.xml")
needle = sys.argv[1].lower()
def b(n): return tuple(map(int, re.findall(r"\d+", n.get("bounds", ""))))
root = next(t.iter("node"))
W, H = b(root)[2], b(root)[3]
print("window=%dx%d %s" % (W, H, "wide" if W > H else "tall"))
box = [n for n in t.iter("node") if n.get("resource-id", "").endswith(":id/chat_input")]
print("chat_open=%s" % ("yes " + str(b(box[0])) if box else "no"))
for n in t.iter("node"):
    if needle and (needle in n.get("text", "").lower() or needle in n.get("content-desc", "").lower()
                   or needle in n.get("resource-id", "").lower()):
        print("match text=%r desc=%r id=%s bounds=%s" % (n.get("text", "")[:40], n.get("content-desc", "")[:40],
                                                       n.get("resource-id", "").split("/")[-1], b(n)))
PY
}
# go_wide / go_tall: turn until the window is wider (taller) than high (wide)
shape() { dump; python3 -c "
import re, xml.etree.ElementTree as ET
n = next(ET.parse('/tmp/ui.xml').iter('node')); x0, y0, x1, y1 = map(int, re.findall(r'\d+', n.get('bounds')))
print('wide' if x1 - x0 > y1 - y0 else 'tall')"; }
go_wide() { turn 1; [ "$(shape)" = wide ] || turn 0; echo "shape now: $(shape)"; }
go_tall() { turn 0; [ "$(shape)" = tall ] || turn 1; echo "shape now: $(shape)"; }
chat_up() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "chat_input" | grep -qv '^0$'; }
# open_chat <needle>: Joybot's button, unless the chat is already open (a room's first-visit tip opens it by itself)
open_chat() { chat_up || { tap_text "$1" >/dev/null 2>&1; settle 10; }; }
# the clickable just right of SpriteLab's name box: its Undo button (icon only, so no text to find it by)
sprite_undo_at() { python3 - <<'PY'
import re, xml.etree.ElementTree as ET
ns = list(ET.parse("/tmp/ui.xml").iter("node"))
def b(n): return list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
edit = next((n for n in ns if n.get("class") == "android.widget.EditText"
             and not n.get("resource-id", "").endswith(":id/chat_input")), None)   # the room's name box, not the chat's
if edit is not None:
    e = b(edit); cy = (e[1] + e[3]) // 2
    right = sorted((b(n) for n in ns if n.get("clickable") == "true" and b(n)[0] >= e[2] - 2 and b(n)[1] <= cy <= b(n)[3]),
                   key=lambda r: r[0])
    if right: print((right[0][0] + right[0][2]) // 2, cy)
PY
}

through_intro
settle 3
adb shell settings put system accelerometer_rotation 0
adb logcat -c

echo "######## VisLab: the look keeps playing; his changes land in the open look"
start_room com.fadcam.vislab.room.VisLabActivity
go_wide; settle 6
shot vislab_wide; facts vislab_wide "Joybot"
open_chat "=Joybot"
shot vislab_chat_open; facts vislab_chat_open "Joybot"
probe --es do tool --es tool vislab_looks --es args "'{}'"
probe_log 1
LOOK=$(adb logcat -d -s JoybotProbe:I | grep "vislab_looks" | tail -1 | python3 -c "
import re, sys
s = sys.stdin.buffer.read().decode('utf-8', 'replace')
m = re.findall(r'• “[^”]*” \(([^)]+)\)', s)   # a look not on screen: its id
print(m[0] if m else '')")
echo "look to pick: $LOOK"
probe --es do tool --es tool vislab_pick_look --es args "'{\"look\":\"$LOOK\"}'" --es request v1
probe_log 1
facts vislab_after_pick "Joybot"
echo "== a fling on the look beside the chat: the next look (the room's own gesture)"
swipe 500 500 150 500 250; settle 4
shot vislab_after_fling; facts vislab_after_fling "Joybot"
key KEYCODE_BACK; settle 6
facts vislab_after_back "Joybot"
key KEYCODE_BACK; settle 4

echo "######## TextLab (always upright: a panel on a tablet, its own screen on a phone)"
start_room cc.joycreator.textlab.TextLabActivity
shot textlab; facts textlab "Joybot"
open_chat "Joybot, your helper"
shot textlab_chat_open; facts textlab_chat_open "Joybot"
probe --es do tool --es tool textlab_looks --es args "'{}'"
probe_log 1
TLOOK=$(adb logcat -d -s JoybotProbe:I | grep "textlab_looks" | tail -1 | python3 -c "
import re, sys
s = sys.stdin.buffer.read().decode('utf-8', 'replace'); m = re.search(r'looks: (.*?)\.', s)
names = [x.strip() for x in m.group(1).split(',')] if m else []
print(names[1] if len(names) > 1 else (names[0] if names else ''))")
echo "look to pick: $TLOOK"
probe --es do tool --es tool textlab_pick_look --es args "'{\"look\":\"$TLOOK\"}'" --es request t1
probe_log 1
shot textlab_after_pick; facts textlab_after_pick "Joybot"
key KEYCODE_BACK; settle 6
facts textlab_after_back "Joybot"
adb shell am force-stop "$PKG"; settle 3

adb shell settings put system user_rotation 0
adb logcat -d -s JoybotProbe:I ChatArrival:I AndroidRuntime:E | tail -60
echo "script done"
