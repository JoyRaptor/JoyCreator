# TAB-1 K7b: Joybot's chat stands INSIDE Studio on a wide window, so the work beside it stays touchable.
# Demo project; sideways: open the chat, tap and scrub the timeline beside it (the chat must stay, the playhead
# must move), type without sending, turn and turn back (words kept), close. Upright: a phone keeps the chat's
# own screen; a tablet puts the panel along the bottom. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 7; }
open_chat() {
    tap_text "btn_ai_assistant" >/dev/null 2>&1 || { shot "no_joybot_button_$1"; dump "no_joybot_button_$1"; return 1; }
    settle 10
}
# facts <name>: the resumed screen, whether the chat's box is up, the playhead's time, and what the box holds.
facts() {
    dump "$1"
    echo "== $1"
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
    python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
t = ET.parse("/tmp/ui.xml")
def node(rid):
    for n in t.iter("node"):
        if n.get("resource-id", "").endswith(":id/" + rid):
            return n
    return None
box = node("chat_input")
tc = node("time_current")
print("chat_open=%s" % ("yes" if box is not None else "no"))
print("chat_box_text=%s" % (box.get("text") if box is not None else ""))
print("time_current=%s" % (tc.get("text") if tc is not None else "?"))
tl = node("editor_timeline_view")
if tl is not None:
    l, tp, r, b = map(int, re.findall(r"\d+", tl.get("bounds")))
    print("timeline=%d %d %d %d" % (l, tp, r, b))
PY
}
timeline_at() {   # timeline_at <fraction of its width> -> "x y" at its middle height
    python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if n.get("resource-id", "").endswith(":id/editor_timeline_view"):
        l, t, r, b = map(int, re.findall(r"\d+", n.get("bounds")))
        print(int(l + (r - l) * float(sys.argv[1])), (t + b) // 2)
        break
PY
}

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; key KEYCODE_BACK; settle 2; done
adb shell settings put system accelerometer_rotation 0

echo "== sideways: the chat beside the work"
turn 1
shot "studio_sideways"
if open_chat side; then
    shot "chat_open"
    facts chat_open
    set -- $(timeline_at 0.15)
    if [ -n "${1:-}" ]; then
        echo "== tap the timeline at $1,$2 with the chat open"
        tap "$1" "$2"; settle 3
        shot "after_timeline_tap"
        facts after_timeline_tap
        set -- $(timeline_at 0.10) $(timeline_at 0.40)
        echo "== scrub the timeline from $3,$4 to $1,$2"
        swipe "$3" "$4" "$1" "$2" 600; settle 3
        shot "after_timeline_scrub"
        facts after_timeline_scrub
        echo "== tap the play button, then pause"
        tap_text "btn_play" >/dev/null 2>&1 && { settle 3; shot "after_play"; facts after_play; tap_text "btn_play" >/dev/null 2>&1; settle 2; }
    else
        echo "no timeline found in the dump"
    fi
    echo "== typed, not sent, then turned and turned back"
    tap_text "chat_input" >/dev/null 2>&1; settle 2
    adb shell input text "typed_not_sent"; settle 2
    shot "typed"          # the keyboard stays up: Back with no keyboard closes the chat, by design
    turn 0; shot "turned_upright"; facts turned_upright
    turn 1; shot "turned_back"; facts turned_back
    # A sideways phone's keyboard fills the screen: put it away (one Back) before reaching for the close button.
    adb shell dumpsys input_method | grep -q "mInputShown=true" && { key KEYCODE_BACK; settle 3; }
    shot "keyboard_away"; facts keyboard_away
    tap_text "chat_back" >/dev/null 2>&1; settle 6
    shot "closed"; facts closed
    echo "== reopen: the conversation is kept"
    if open_chat reopen; then shot "reopened"; facts reopened; tap_text "chat_back" >/dev/null 2>&1; settle 6; fi
fi

echo "== Back closes the chat before the editor"
turn 1
if open_chat back; then key KEYCODE_BACK; settle 6; shot "after_back"; facts after_back; fi

echo "== upright: a phone keeps the chat's own screen, a tablet a panel below"
turn 0
if open_chat upright; then
    shot "upright_chat"; facts upright_chat
    tap_text "chat_back" >/dev/null 2>&1; settle 6
fi

adb shell settings put system user_rotation 0
adb logcat -d -s ChatArrival:I AndroidRuntime:E | tail -60
echo "script done"
