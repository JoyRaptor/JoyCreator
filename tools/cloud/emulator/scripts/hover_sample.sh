# HOVER-1: press and hold two icon buttons in each room and photograph the label that comes up. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

start_room() { local a="$1"; shift; adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1; settle 10; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
# icons: clickable/long-clickable views that carry a description and no text of their own: "x y description"
icons() { dump; python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    d = (n.get('content-desc') or '').strip()
    if not d or (n.get('text') or '').strip() or n.get('clickable') != 'true' or n.get('enabled') != 'true': continue
    x0, y0, x1, y1 = map(int, re.findall(r'\d+', n.get('bounds')))
    if x1 - x0 > 220 or y1 - y0 > 220 or x1 <= x0: continue
    print((x0 + x1) // 2, (y0 + y1) // 2, d.replace('\n', ' '))
PY
}
room() {   # room <name>: all icon names are printed; the first and the last are held
    shot "$1"
    icons > "$OUT/icons_$1.txt"
    echo "-- $1: $(wc -l < "$OUT/icons_$1.txt") named icon buttons"; sed 's/^/   /' "$OUT/icons_$1.txt" | head -14
    local i=0 line x y d
    for line in "$(head -2 "$OUT/icons_$1.txt" | tail -1)" "$(tail -1 "$OUT/icons_$1.txt")"; do
        [ -n "$line" ] || continue
        i=$((i + 1)); read -r x y d <<<"$line"
        adb shell input swipe "$x" "$y" "$x" "$y" 2600 &
        sleep 1.6; shot "$1_hold$i"; wait
        echo "   held $i: $d at $x,$y"; settle 2
    done
    adb shell am force-stop "$PKG"; settle 2
}

through_intro
settle 3
room lobby
launch_app; settle 10; tap_text "demo project" >/dev/null 2>&1; settle 18; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; room studio
start_room com.fadcam.vislab.room.VisLabActivity --ez vislab_still true; room vislab
start_room cc.joycreator.textlab.TextLabActivity; room textlab
start_room cc.joycreator.joybrush.android.JoyBrushActivity; room joybrush
start_room com.fadcam.MainActivity --es open_overlay library; room library
start_room com.fadcam.MainActivity --ei navigate_to_tab 0; room capture
start_room cc.joycreator.avatar.AvatarRoomActivity; room avatar
start_room com.fadcam.ui.faditor.ai.ChatAssistantActivity --es chat_room LOBBY; room joybot_chat
echo "script done"
