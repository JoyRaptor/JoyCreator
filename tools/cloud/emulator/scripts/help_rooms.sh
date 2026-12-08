# BOT-2: open Joybot in each room and photograph the idea buttons. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

texts() { dump; python3 - <<'PY'
import xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    t = (n.get('text') or '').replace('\n', ' / ')
    if t: print(t)
PY
}
start_room() { local a="$1"; shift; adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1; settle 10; }
through_intro
settle 3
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
