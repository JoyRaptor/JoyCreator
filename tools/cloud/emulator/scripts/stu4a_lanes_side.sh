# STU-4a: a sprite drawer's Lanes tab held sideways (tablet both ways round, phone on its side): both rows of pills
# ("New lane  Above Below" and "Move  Up a lane / Down a lane") must sit fully inside the drawer and the window, and
# not on top of each other (owner 10-15: "Lanes tab pills sit over the preview edge").
# The sprite project from assets/sprite_fx is opened from the lobby; a hold on the sprite (middle of the
# picture) opens its drawer; "Above" puts it on a new lane so the Move row shows too; then each turn is measured:
# the drawer box from the app's view tree (dumpsys), the pills from the screen list.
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

open_lanes() {
    if ! drawer_up; then
        local c=$(idxy player_container)
        [ -n "$c" ] || return 1
        # a hold on the sprite opens its full drawer (a double-tap opens it collapsed, with the frames palette)
        set -- $c
        adb shell input swipe $1 $2 $1 $2 900; settle 5
        tap_text "Got it" >/dev/null 2>&1 && { settle 1; adb shell input swipe $1 $2 $1 $2 900; settle 5; }
        # the selected sprite's full drawer also comes from the toolbar's Motion Blur tool (it opens the Effects tab)
        drawer_up || { tap_text "=Motion Blur" >/dev/null 2>&1; settle 5; }
        drawer_up || return 1
    fi
    if ! { tap_text "=Lanes" >/dev/null 2>&1 || tap_text "Lanes" >/dev/null 2>&1; }; then
        # a narrow drawer shows only the chosen tab; the others sit along the header's tab strip: swipe it along
        vt; local strip=$(tabstrip)
        if [ -n "$strip" ]; then
            set -- $strip
            # fling it to its end (unchosen tabs are bare icons, so they cannot be found by name); Lanes is the
            # sprite drawer's last tab, so it then sits at the strip's right edge
            local y=$(( ($2 + $4) / 2 ))
            for k in 1 2 3; do adb shell input swipe $(( $3 - 6 )) $y $(( $1 + 6 )) $y 120; settle 1; done
            shot "tabs_swiped"
            tap_text "=Lanes" >/dev/null 2>&1 || adb shell input tap $(( $3 - 30 )) $y
        fi
    fi
    settle 3
    has "=Above"
}

# the Move row shows once the sprite has a lane above or below (the toolbar has its own "Move" tool, so look for its pills)
has_move() { dump >/dev/null; grep -q 'text="Up a lane\|text="Down a lane' /tmp/ui.xml; }

# measure <label>
measure() {
    local label="$1"
    vt "$label"; dump "$label"
    python3 - /tmp/top.txt /tmp/ui.xml "$label" "$HERE_LIB" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
sys.path.insert(0, sys.argv[4])
import viewtree
top, ui, label = sys.argv[1], sys.argv[2], sys.argv[3]
vs = [v for v in viewtree.views(top) if v["vis"]]
def first(pred):
    return next((v["box"] for v in vs if pred(v) and v["box"][2] > v["box"][0] and v["box"][3] > v["box"][1]), None)
root = first(lambda v: v["id"] == "editor_root") or first(lambda v: True)
W, H = root[2], root[3]
panel = first(lambda v: v["cls"].endswith("ObjectDrawer"))
print("INFO %s window %dx%d, drawer %s" % (label, W, H, panel))
if panel is None:
    print("VERDICT FAIL %s setup: the drawer is not open" % label); sys.exit(0)
try:
    nodes = list(ET.parse(ui).getroot().iter("node"))
except Exception:
    print("VERDICT FAIL %s setup: the screen list could not be read" % label); sys.exit(0)
def box(n):
    return tuple(int(x) for x in re.findall(r"-?\d+", n.get("bounds", "")))
want = {"New lane": "New lane", "Above": "Above", "Below": "Below", "Move": "Move", "Up a lane": "Up a lane", "Down a lane": "Down a lane"}
cands = {}
for n in nodes:
    t = (n.get("text") or "").strip()
    for k in want:
        if t == k or (k in ("Up a lane", "Down a lane") and t.startswith(k)):
            cands.setdefault(k, []).append(box(n))
# the drawer's pills are the ones nearest its "Above" pill (the toolbar also has a "Move" tool)
anchor = cands.get("Above", [None])[0] or cands.get("New lane", [None])[0]
def dist(b):
    return 0 if anchor is None else abs(b[0] - anchor[0]) + abs(b[1] - anchor[1])
found = {k: min(v, key=dist) for k, v in cands.items()}
for k, b in found.items():
    print("INFO %s %s %s" % (label, k, b))
need = ["New lane", "Above", "Below", "Move"]
missing = [k for k in need if k not in found] + ([] if ("Up a lane" in found or "Down a lane" in found) else ["Up/Down a lane"])
if missing:
    print("VERDICT FAIL %s rows: not shown: %s" % (label, ", ".join(missing)))
out, cross = [], []
for k, b in found.items():
    if not (b[0] >= panel[0] and b[2] <= panel[2] and b[1] >= panel[1] and b[3] <= panel[3]): out.append("%s %s" % (k, b))
    if not (b[0] >= 0 and b[2] <= W and b[1] >= 0 and b[3] <= H): out.append("%s off the window" % k)
ks = list(found)
for i in range(len(ks)):
    for j in range(i + 1, len(ks)):
        a, b = found[ks[i]], found[ks[j]]
        if a[0] < b[2] and b[0] < a[2] and a[1] < b[3] and b[1] < a[3]: cross.append("%s/%s" % (ks[i], ks[j]))
print("VERDICT %s %s inside: %s" % ("FAIL" if out else "PASS", label, "; ".join(out) if out else "every pill and label inside the drawer and the window"))
print("VERDICT %s %s apart: %s" % ("FAIL" if cross else "PASS", label, ", ".join(cross) if cross else "no two pills overlap"))
PY
}

case "${EMU_PROFILE:-}" in tablet*) ROTS="0 1";; *) ROTS="1";; esac
LANED=""
for r in $ROTS; do
    adb shell settings put system user_rotation $r; settle 5
    if ! open_lanes; then shot "rot${r}_no_lanes"; vt "rot${r}_no_lanes"; echo "VERDICT FAIL rot$r setup: no Lanes tab"; continue; fi
    if [ -z "$LANED" ]; then
        LANED=1
        # a lone sprite moved to a new lane leaves its old lane empty, and empty lanes are pruned: duplicate it
        # first (toolbar Duplicate on the selected sprite) so two lanes stay, then put one on a new lane above
        if ! has_move; then
            key KEYCODE_BACK; settle 3
            tap_text "=Duplicate" >/dev/null 2>&1; settle 4
            shot duplicated
            open_lanes
            has_move || { tap_text "=Above" >/dev/null 2>&1; settle 4; open_lanes; settle 2; }
        fi
    fi
    has_move || { key KEYCODE_BACK; settle 3; open_lanes; }
    shot "rot${r}_lanes"
    measure "rot$r"
done
echo "script done"
