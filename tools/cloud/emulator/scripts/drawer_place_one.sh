# Owner 12-11: Studio's drawer header showed two place icons (beside / tall column) at once; it should be ONE button
# that shows where the drawer is and moves it on. On a wide window (phone33 sideways, tablet33 sideways) this opens the
# sprite_fx project's sprite drawer and reads its header: exactly one place button whose label says where the drawer
# is and what a tap does (VERDICT one), then three taps visit three places and come back (VERDICT cycle).
. "$HERE_LIB/lib_app.sh"
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"' EXIT
adb shell settings put system accelerometer_rotation 0

has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }

# the sprite project, copied in before the first launch
A="$HERE_LIB/assets/sprite_fx"
P=files/faditor/projects/emu-sprite-fx-0001
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
opened=0
for i in 1 2 3; do
    tap_text "Sprite fx tab" >/dev/null 2>&1 && { opened=1; break; }
    settle 4
done
[ "$opened" = 1 ] || { shot lobby; echo "VERDICT FAIL setup: the sprite project is not in the lobby"; exit 1; }
settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot editor

# tabstrip: the box of the tab strip (the first scroll row inside the drawer's header)
tabstrip() {
    python3 - /tmp/top.txt "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import viewtree
vs = [v for v in viewtree.views(sys.argv[1]) if v["vis"]]
d = next((v["box"] for v in vs if v["cls"].endswith("tools.ObjectDrawer")), None)
if d:
    for v in vs:
        b = v["box"]
        if v["cls"] == "android.widget.HorizontalScrollView" and d[0] <= b[0] and b[2] <= d[2] and d[1] <= b[1] and b[3] <= d[1] + 120 and b[2] > b[0]:
            print(*b); break
PY
}


# open the selected sprite's drawer (toolbar Motion Blur; a hold or double-tap only selects it on these images)
open_drawer() {
    drawer_up && return 0
    local c=$(idxy player_container)
    [ -n "$c" ] && { set -- $c; adb shell "input tap $1 $2"; settle 2; }
    tap_text "=Motion Blur" >/dev/null 2>&1; settle 5
    drawer_up
}


# places: the drawer header's place buttons (content-desc starting "Drawer " or "Tall column"), one per line: desc|bounds
places() {
    dump "$1" >/dev/null
    python3 - /tmp/ui.xml <<'PY'
import re, sys
import xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse(sys.argv[1]).getroot().iter("node"))
except Exception:
    sys.exit(0)
for n in nodes:
    d = (n.get("content-desc") or "").strip()
    if re.match(r"^(Drawer |Tall column)", d):
        print(d + "|" + n.get("bounds", ""))
PY
}
spot() { vt; python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box ObjectDrawer; }

case "${EMU_PROFILE:-}" in tablet*) ROTS="0";; *) ROTS="1";; esac
for r in $ROTS; do
    adb shell settings put system user_rotation $r; settle 5
    if ! open_drawer; then shot "rot${r}_no_drawer"; echo "VERDICT FAIL rot$r setup: no drawer"; continue; fi
    shot "rot${r}_header"
    places "rot${r}_header" > /tmp/p0.txt
    cat /tmp/p0.txt | sed "s/^/INFO rot$r place button: /"
    n=$(grep -c . /tmp/p0.txt)
    if [ "$n" = 1 ] && grep -q ': tap' /tmp/p0.txt; then echo "VERDICT PASS rot$r one: one place button, its label says where and what a tap does"
    else echo "VERDICT FAIL rot$r one: $n place buttons (want one that says where the drawer is and what a tap does)"; fi
    first=$(cut -d'|' -f1 /tmp/p0.txt | head -1)
    descs="$first"
    for k in 1 2 3; do
        b=$(cut -d'|' -f2 /tmp/p0.txt | head -1 | grep -o '[0-9]\+' | tr '\n' ' ')
        [ -n "$b" ] || break
        set -- $b
        adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); settle 5
        drawer_up || open_drawer
        shot "rot${r}_tap$k"
        places "rot${r}_tap$k" > /tmp/p0.txt
        d=$(cut -d'|' -f1 /tmp/p0.txt | head -1)
        echo "INFO rot$r after tap $k: '$d', drawer $(spot)"
        descs="$descs
$d"
    done
    if [ "$n" = 1 ]; then
        uniq3=$(echo "$descs" | head -3 | sort -u | grep -c .)
        last=$(echo "$descs" | tail -1)
        if [ "$uniq3" = 3 ] && [ "$last" = "$first" ]; then echo "VERDICT PASS rot$r cycle: three taps visit three places and come back"
        else echo "VERDICT FAIL rot$r cycle: places seen: $(echo "$descs" | tr '\n' ';')"; fi
    fi
    key KEYCODE_BACK; settle 3
done
echo "script done"
