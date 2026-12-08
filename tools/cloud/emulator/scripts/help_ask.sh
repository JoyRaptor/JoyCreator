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
# The emulator keyboard drops letters, so it is switched off and the text goes straight into the box; the two taps are
# found once (a layout dump takes a minute here while Joybot moves) and reused.
ask() {   # ask <tag> <question>
    adb shell input tap $IX $IY; settle 1
    adb shell input text "$(echo "$2" | sed 's/ /%s/g')"; settle 3
    adb shell input tap $SX $IY; settle 6
    echo "######## Q[$1]: $2"
    shot "q_$1"
}

through_intro
settle 3
for k in $(adb shell ime list -s | tr -d ''); do adb shell ime disable "$k"; done
adb shell am force-stop "$PKG"; settle 2
start_room com.fadcam.ui.faditor.ai.ChatAssistantActivity --es chat_room LOBBY
shot chat_open
IX=400; IY=2061; SX=1023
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
texts | tail -60
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
