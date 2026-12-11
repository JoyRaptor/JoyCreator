# STU-4t: an object drawer's tab strip must show more than the chosen tab when there are more (a phone on its side
# made the strip so narrow the chosen pill filled it and the other tabs sat past the edge with no sign).
# The sprite_fx project's sprite drawer (Transform, FX, Lanes) is opened from the toolbar's Motion Blur tool; the
# header's tab strip and its pills are read from the app's view tree. VERDICT PASS when at least two tabs show 12dp or
# more inside the strip (or all of them fit).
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

# measure <label>: how many tabs show at least 12dp inside the header's tab strip
measure() {
    local label="$1"
    vt "$label"
    python3 - /tmp/top.txt "$label" "$HERE_LIB" "$(adb shell wm density | grep -o '[0-9]*' | tail -1)" <<'PY'
import sys
sys.path.insert(0, sys.argv[3])
import viewtree
top, label, dpi = sys.argv[1], sys.argv[2], int(sys.argv[4] or 160)
d = dpi / 160.0
print("VERDICT %s %s tabs: %s" % viewtree.tab_peek(top, d, label))
PY
}

case "${EMU_PROFILE:-}" in tablet*) ROTS="1 0";; *) ROTS="1";; esac
for r in $ROTS; do
    adb shell settings put system user_rotation $r; settle 5
    if ! open_drawer; then shot "rot${r}_no_drawer"; vt "rot${r}_no_drawer"; echo "VERDICT FAIL rot$r setup: no drawer"; continue; fi
    shot "rot${r}_tabs"
    measure "rot$r"
    key KEYCODE_BACK; settle 3
done
echo "script done"
