# TAB-1 K7, second look: a drawer standing beside, then the chat as the second panel; and the chat opened outside
# Studio (Settings > AI and Joybot), where the panel is its own window and the screen beside it stays usable, with the
# "Side panel / Floating card" choice. Sourced by run.sh. (TextLab is left out: its look rendering starves the
# emulator's software GPU.)
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 7; }
close_chat() { tap_text "chat_back" >/dev/null 2>&1; settle 6; }

through_intro
settle 3
adb shell settings put system accelerometer_rotation 0

echo "== outside Studio: Settings > AI and Joybot"
tap_text "=Setup" >/dev/null 2>&1 || tap_text "Setup" >/dev/null 2>&1; settle 5
shot setup
for i in 1 2 3 4; do
    tap_text "AI and Joybot" >/dev/null 2>&1 && break
    swipe 500 1500 500 600; settle 2
done
settle 12
shot lobby_chat_settings
dump lobby_chat_settings
# the dialog stands in the middle of the screen: scroll inside it down to the arrival choices
read -r W H < <(adb exec-out screencap -p | python3 -c 'import sys,struct; d=sys.stdin.buffer.read(24); print(*struct.unpack(">II",d[16:24]))')
for i in 1 2 3; do
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Floating card" | grep -qv '^0$' && break
    swipe $((W * 46 / 100)) $((H * 55 / 100)) $((W * 46 / 100)) $((H * 30 / 100)) 500; settle 2; dump lobby_chat_settings
done
shot lobby_chat_settings_scrolled
tap_text "=Cancel" >/dev/null 2>&1 || tap_text "=CANCEL" >/dev/null 2>&1 || key KEYCODE_BACK; settle 4
shot lobby_chat_panel
dump lobby_chat_panel
for r in 1 0; do
    turn "$r"; shot "lobby_chat_turned_$r"
done
echo "== a touch beside it reaches the screen below"
dump lobby_chat_before_close
close_chat
shot lobby_closed
adb shell am force-stop "$PKG"; settle 2; launch_app; settle 12

echo "== a drawer standing beside, then the chat"
tap_text "demo project" >/dev/null 2>&1; settle 20
shot studio
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; key KEYCODE_BACK; settle 2; done
for r in 0 1; do
    turn "$r"
    if tap_text "=Opacity" >/dev/null 2>&1; then
        settle 5; shot "r${r}_drawer"
        if tap_text "btn_ai_assistant" >/dev/null 2>&1; then
            settle 10; shot "r${r}_drawer_and_chat"; close_chat
        fi
        shot "r${r}_drawer_after"
        tap_text "=Opacity" >/dev/null 2>&1; settle 3
    else
        shot "r${r}_no_opacity"; dump "r${r}_no_opacity"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
    fi
done

adb shell settings put system user_rotation 0
adb logcat -d -s ChatArrival:I AndroidRuntime:E | tail -30
echo "script done"
