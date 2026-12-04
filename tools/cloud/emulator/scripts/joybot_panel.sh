# TAB-1 K7: Joybot's chat. Upright phone: the full screen as before. Sideways and on a tablet: a panel beside the work.
# The demo project in Studio; open the chat, type without sending, turn the device, close, reopen; a small drawer
# standing beside; then one other room (TextLab). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 7; }
open_chat() {
    tap_text "btn_ai_assistant" >/dev/null 2>&1 || { shot "no_joybot_button_$1"; dump "no_joybot_button_$1"; return 1; }
    settle 10
}
chat_facts() {
    dump "$1"
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
    python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "chat_input" | head -2
}

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; key KEYCODE_BACK; settle 2; done
adb shell settings put system accelerometer_rotation 0

for r in 0 1; do
    turn "$r"
    shot "r${r}_studio"
    if open_chat "r$r"; then
        shot "r${r}_chat"
        chat_facts "r${r}_chat"
        if [ "$r" = 0 ]; then
            tap_text "chat_input" >/dev/null 2>&1; settle 2
            adb shell input text "typed_not_sent"; settle 2
            shot "r${r}_chat_typing_keyboard"
            key KEYCODE_BACK; settle 3
            echo "== turned with the chat open"
            turn 1; shot "turned_to_1_chat"; chat_facts turned_to_1_chat
            turn 0; shot "turned_back_chat"; chat_facts turned_back_chat
        fi
        tap_text "chat_back" >/dev/null 2>&1; settle 6
        shot "r${r}_closed"
    fi
done

echo "== reopen: the conversation is kept"
turn 1
if open_chat reopen; then shot reopen_chat; chat_facts reopen_chat; tap_text "chat_back" >/dev/null 2>&1; settle 6; fi

echo "== a drawer standing beside, then the chat"
for r in 0 1; do
    turn "$r"
    if tap_text "tool_volume" >/dev/null 2>&1; then
        settle 4; shot "r${r}_drawer"
        if open_chat "r${r}_drawer"; then shot "r${r}_drawer_and_chat"; tap_text "chat_back" >/dev/null 2>&1; settle 6; fi
        shot "r${r}_drawer_after"
        tap_text "tool_volume" >/dev/null 2>&1; settle 3
    else
        echo "no volume tool on screen at rotation $r"
    fi
done

echo "== another room: TextLab"
for r in 0 1; do
    turn "$r"
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 15
    shot "r${r}_textlab"
    if tap_text "Joybot" >/dev/null 2>&1; then
        settle 10; shot "r${r}_textlab_chat"; tap_text "chat_back" >/dev/null 2>&1; settle 5
    else
        dump "r${r}_textlab"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
    fi
    key KEYCODE_BACK; settle 3
done

adb shell settings put system user_rotation 0
adb logcat -d -s ChatArrival:I AndroidRuntime:E | tail -60
echo "script done"
