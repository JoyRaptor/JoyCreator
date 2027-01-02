# The phone build that holds Joy Creator and Joy Portal, before it goes on a phone: Studio's editor with a picture in it
# (upright, sideways, played, closed and opened again) and Joy Portal's room (door in the lobby, room, Back). Says FAIL when a place was not reached.
# limit: 1500
. "$HERE_LIB/lib_app.sh"
ok() { echo "PASS  $1"; }
bad() { echo "FAIL  $1"; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
words() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }

adb logcat -G 8M >/dev/null 2>&1
seed_picture_project && ok "a picture is in a Studio project" || bad "a picture is in a Studio project"
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
F=$(front); echo "front: $F"
case "$F" in *aditor*|*tudio*) ok "Studio's editor is open";; *) bad "Studio's editor is open";; esac
shot studio_editor; words studio_editor 50
# Add, pressed where it lies: its word is under the edge the reader of the screen sees, so by name it is never touched
read -r X Y <<< "$(python3 - <<'PY'
import re
m = re.search(r'tool_add_asset"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', open('/tmp/ui.xml', encoding='utf-8').read())
print(*([(int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2] if m else [0, 0]))
PY
)"
adb shell input tap "$X" "$Y"; settle 3; shot studio_add; dump studio_add
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add image" | grep -qv '^0$' && ok "Studio's Add opens" || bad "Studio's Add opens"
key KEYCODE_BACK; settle 2
tap_text "Play" >/dev/null 2>&1; settle 3; shot studio_played; tap_text "Pause" >/dev/null 2>&1; settle 1
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; settle 6; shot studio_sideways
adb shell settings put system user_rotation 0; settle 5; shot studio_upright_again
for k in 1 2 3; do case "$(front)" in *MainActivity*) break;; esac; key KEYCODE_BACK; settle 3; done
shot after_studio; echo "front: $(front)"

adb shell am force-stop "$PKG"; settle 2
# the seed above turned the system's file picker on, and with it the app asks for its folder before the lobby
for p in com.android.documentsui com.google.android.documentsui; do adb shell pm disable-user --user 0 $p >/dev/null 2>&1; done
# the project was made by the old lobby's buttons; people meet the new one, a page with a panel for every room
adb shell "run-as $PKG rm -f shared_prefs/lobby_comic.xml"
launch_app; settle 9; shot lobby
# its pictures move, and then the screen's list does not always come: asked again, and never an old list kept
dump() {
    local i
    for i in 1 2 3 4 5; do
        adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml" >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml && return 0
        sleep 1
    done
    : > /tmp/ui.xml
}
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
dump; grep -q "MusicScape: " /tmp/ui.xml && ok "the new lobby is the one that opens" || bad "the new lobby is the one that opens"
adb shell settings put system user_rotation 1; settle 6; shot lobby_sideways
adb shell settings put system user_rotation 0; settle 5
IN=0
for k in 1 2 3; do
    P=$(middle "Portal: "); echo "Portal's panel: ${P:-not found}"
    [ -n "$P" ] && { adb shell input tap $P; settle 6; case "$(front)" in *PortalActivity*) IN=1; ok "the lobby's door opens Joy Portal"; break;; esac; }
    settle 2
done
[ $IN = 1 ] || { bad "the lobby's door opens Joy Portal"; shot lobby_no_portal; words lobby_no_portal 60; adb root >/dev/null 2>&1; settle 4
    adb shell am start -n "$PKG/cc.joycreator.portal.PortalActivity" 2>&1 | tail -2; settle 8; }
case "$(front)" in *PortalActivity*) ok "Joy Portal's room is in front";; *) bad "Joy Portal's room is in front";; esac
settle 30; shot portal_room; words portal_room 60    # a web page inside the app: slow to come on a cloud phone
swipe 540 1650 540 850 400; settle 2; shot portal_lower
adb shell settings put system user_rotation 1; settle 6; shot portal_sideways
case "$(front)" in *PortalActivity*) ok "Joy Portal stays when turned";; *) bad "Joy Portal stays when turned";; esac
adb shell settings put system user_rotation 0; settle 5; shot portal_upright_again
key KEYCODE_BACK; settle 4; shot portal_back; echo "front: $(front)"

# Capture, by its panel: its first page, as nothing there was picked yet, and from there the camera
P=$(middle "Capture: "); [ -n "$P" ] && { adb shell input tap $P; settle 9; }
shot capture_first_page; words capture_first_page 50
grep -q "Advanced voice" /tmp/ui.xml && ok "Capture's panel opens its first page" || bad "Capture's panel opens its first page"
P=$(middle "The camera, nothing else"); [ -n "$P" ] && { adb shell input tap $P; settle 10; }
shot capture; words capture 50
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "capture_settings" | grep -qv '^0$' && ok "Capture's camera opens, with its settings button" || bad "Capture's camera opens, with its settings button"

C=$(adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG" | head -5)
[ -z "$C" ] && ok "nothing fell over or froze" || { bad "nothing fell over or froze"; echo "$C"; adb logcat -d -s AndroidRuntime:E | tail -40; }
echo "script done"
