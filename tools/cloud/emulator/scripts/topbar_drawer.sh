# UI-TOPBAR, the tablet half: with the top bar's five controls moved into the play row (every case but an upright
# phone), a Studio drawer that opens as a side panel must not cover them, and must start below the status bar.
# A blank audio project, Add > Black clip for a picture, a double-tap on the clip opens its drawer (no
# file and no folder needed: the API 33 images skip the folder step with the picker off); each turn of the screen is
# measured from the screen list: the drawer's box (the panel holding its tabs), the five controls by their ids.
# Prints VERDICT lines per turn: side (a panel, not across the screen), top (starts at or below the empty top bar),
# controls (Back, pin, title, Export, Joybot each fully outside the panel). Screenshots are the look.
. "$HERE_LIB/lib_app.sh"
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"' EXIT
adb shell settings put system accelerometer_rotation 0

through_intro; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Blank audio project" >/dev/null 2>&1 || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; exit 1; }
settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done

TABS="Transform Effects Level"   # drawer tab names not also on the bottom tool bar (Move, Text, Clean are)
drawer_up() { dump >/dev/null; python3 - /tmp/ui.xml $TABS <<'PY'
import sys, xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot(); want = set(sys.argv[2:])
hit = {x.get("text") or x.get("content-desc") for x in r.iter("node")} & want
sys.exit(0 if hit else 1)
PY
}
open_drawer() {
    drawer_up && return 0
    if [ -z "$ADDED" ]; then
        ADDED=1
        # a picture first (a Black clip; no file needed)
        tap_text "=Add" >/dev/null 2>&1; settle 3
        tap_text "Black clip" >/dev/null 2>&1; settle 6
        for k in 1 2; do tap_text "=OK" >/dev/null 2>&1; settle 2; done
        shot black_added
    fi
    # double-tap the clip just right of the playhead (the playhead sits mid-timeline; the clip starts there)
    local xy
    for dx in 80 200 40; do
        dump >/dev/null
        xy=$(python3 - /tmp/ui.xml $dx <<'PY'
import re, sys, xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot()
for n in r.iter("node"):
    if n.get("resource-id", "").endswith(":id/editor_timeline_view"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x0 + x1) // 2 + int(sys.argv[2]), y0 + (y1 - y0) * 48 // 100); break
PY
)
        [ -n "$xy" ] || break
        adb shell "input tap $xy & sleep 0.12; input tap $xy"; settle 4
        drawer_up && { echo "drawer opened by a double-tap at $xy"; return 0; }
    done
    # else the Adjust tool by its id (it may sit off screen in the scrolling tool row)
    dump >/dev/null
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot()
for n in r.iter("node"):
    if n.get("resource-id", "").endswith(":id/tool_adjustment"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
)
    if [ -n "$xy" ]; then adb shell input tap $xy; settle 4; drawer_up && { echo "drawer opened by the Adjust tool"; return 0; }; fi
    shot no_drawer_try
    return 1
}

# measure <label>: one VERDICT line per rule, from the current screen list
measure() {
    local label="$1"
    dump "$label" >/dev/null
    python3 - /tmp/ui.xml "$label" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot(); label = sys.argv[2]
parent = {c: p for p in root.iter() for c in p}
def box(n): return tuple(map(int, re.findall(r"\d+", n.get("bounds", "[0,0][0,0]"))))
nodes = [n for n in root.iter("node")]
W = max(box(n)[2] for n in nodes); H = max(box(n)[3] for n in nodes)
TABS = {"Transform", "Effects", "Level"}
anchor = next((n for n in nodes if (n.get("text") or n.get("content-desc")) in TABS), None)
if anchor is None:
    print("VERDICT FAIL %s setup: the drawer is not open" % label); sys.exit(0)
# the panel: the widest ancestor of the anchor still narrower than 60% of the screen
panel, n = None, anchor
while n in parent:
    n = parent[n]
    if n.tag != "node": break
    b = box(n)
    if b[2] - b[0] < 0.6 * W: panel = b
    else: break
print("INFO %s screen %dx%d, panel %s" % (label, W, H, panel))
if panel is None or panel[2] - panel[0] >= 0.6 * W:
    print("INFO %s the drawer drops across the screen here (not a side panel); nothing to check" % label); sys.exit(0)
print("VERDICT PASS %s side: a side panel %d px wide" % (label, panel[2] - panel[0]))
ids = {"btn_close": "Back", "btn_asset_browser": "pin", "editor_title": "title", "btn_export": "Export", "btn_ai_assistant": "Joybot"}
bar = next((box(n) for n in nodes if n.get("resource-id", "").endswith(":id/editor_top_bar")), None)
top_ok = panel[1] > 0 and (bar is None or panel[1] >= bar[3])
print("VERDICT %s %s top: panel top %d, empty top bar ends %s" % ("PASS" if top_ok else "FAIL", label, panel[1], bar[3] if bar else "n/a"))
bad, seen = [], []
for n in nodes:
    rid = n.get("resource-id", "").split(":id/")[-1]
    if rid in ids:
        b = box(n); seen.append(ids[rid])
        if b[2] <= b[0] or b[3] <= b[1]: continue
        if not (b[2] <= panel[0] or b[0] >= panel[2] or b[3] <= panel[1] or b[1] >= panel[3]):
            bad.append("%s %s" % (ids[rid], b))
missing = [v for v in ids.values() if v not in seen]
if bad: print("VERDICT FAIL %s controls: under the panel: %s" % (label, "; ".join(bad)))
elif missing: print("VERDICT FAIL %s controls: not on screen: %s" % (label, ", ".join(missing)))
else: print("VERDICT PASS %s controls: all five outside the panel" % label)
PY
}

for r in 0 1; do
    adb shell settings put system user_rotation $r; settle 6
    if ! open_drawer; then shot "rot${r}_no_drawer"; listing "rot${r}_no_drawer" 50; echo "VERDICT FAIL rot$r setup: drawer did not open"; continue; fi
    settle 2
    shot "rot${r}_drawer"; measure "rot$r"
done
adb shell settings put system user_rotation 0; settle 4
echo "script done"
