# BOT-2: ask Joybot a dozen of the 12-05 help topics with NO AI key (the offline help path) and print what he answers,
# then open him in each room and photograph the idea buttons. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

texts() { dump; python3 - <<'PY'
import xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    t = (n.get('text') or '').replace('\n', ' / ')
    if t: print(t)
PY
}
start_room() { local a="$1"; shift; adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1; settle 10; }
ask() {   # ask <tag> <question>
    tap_text "chat_input" >/dev/null 2>&1; settle 1
    adb shell input text "$(echo "$2" | sed 's/ /%s/g')"; settle 1
    tap_text "chat_send" >/dev/null 2>&1; settle 5
    echo "######## Q[$1]: $2"
    texts | awk -v q="$2" 'index($0,q){seen=1;next} seen' | head -12
    shot "q_$1"
}

through_intro
settle 3
adb shell am force-stop "$PKG"; settle 2
start_room com.fadcam.ui.faditor.ai.ChatAssistantActivity --es chat_room LOBBY
shot chat_open; texts | head -30
ask motion "how do I record only on motion"
ask merge "how do I merge sprite sheets"
ask pack "how do I remove a joy pack"
ask pill "what is the little pill at the top"
ask icon "how do I change the app icon"
ask avatar "how do I export my avatar"
ask green "how do I use a green screen"
ask order "what is true layer order"
ask small "how do I export a smaller file"
ask trim "how do I trim several objects at once"
ask paper "how do I flag a paper"
ask drag "how do I make the brush bigger"
ask psd "how do I export a psd"
ask beside "can the chat sit beside my work"
ask solid "how do I add a solid colour clip"
ask scene "how do I make an avatar scene"
key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 3

echo "######## Idea buttons room by room"
room() {   # room <name> <needle for Joybot's button>
    shot "room_$1"
    if tap_text "$2" >/dev/null 2>&1; then settle 9; shot "room_$1_joybot"; echo "-- $1:"; texts | tail -14
    else echo "-- $1: NO Joybot button"; dump "room_$1"; fi
    adb shell am force-stop "$PKG"; settle 2
}
launch_app; settle 10; room lobby "lobby_bot"
launch_app; settle 10; tap_text "demo project" >/dev/null 2>&1; settle 18; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; room studio "btn_ai_assistant"
start_room com.fadcam.vislab.room.VisLabActivity --ez vislab_still true; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; room vislab "Joybot"
start_room cc.joycreator.textlab.TextLabActivity; room textlab "Joybot"
start_room cc.joycreator.joybrush.android.JoyBrushActivity; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; room joybrush "Joybot"
adb shell am start -n "$PKG/com.fadcam.MainActivity" -a com.fadcam.ACTION_SHOW_RECORDS >/dev/null; settle 10; room library_classic "action_joybot"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay library >/dev/null; settle 10; room library "Joybot"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null; settle 10; room capture "Joybot"
start_room cc.joycreator.avatar.AvatarRoomActivity; room avatar "Joybot"
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
