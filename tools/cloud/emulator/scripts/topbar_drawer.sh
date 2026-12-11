# UI-TOPBAR, the tablet half: with the top bar's five controls moved into the play row (every case but an upright
# phone), a Studio drawer that opens as a side panel must not cover them, and must start below the status bar.
# A blank audio project, the Text tool adds a title; two Backs end typing (a blinking cursor blocks the screen list), a
# double-tap on the title opens its drawer (no file and no folder needed: the API 33 images skip the folder step with the picker off); each turn of the screen is
# measured from the screen list: the drawer's box (the panel holding its Outline row), the five controls by their ids.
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
# the New Project sheet slides in; a tap while it moves misses (run 48785628068): try a few times
blank=0
for i in 1 2 3 4; do
    tap_text "Blank audio project" >/dev/null 2>&1 && { blank=1; break; }
    tap_text "Start one" >/dev/null 2>&1 || tap_text "New project" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
    settle 4
done
[ "$blank" = 1 ] || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; exit 1; }
settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done

drawer_up() { dump >/dev/null; python3 - /tmp/ui.xml <<'PY'
import sys, xml.etree.ElementTree as ET
try: r = ET.parse(sys.argv[1]).getroot()
except Exception: sys.exit(1)
hit = {(x.get("text") or x.get("content-desc") or "").strip() for x in r.iter("node")} & {"Outline", "Glow", "+ Save look", "Save look"}
sys.exit(0 if hit else 1)
PY
}
# idxy <id>: the centre of the view with that resource id, from a fresh dump
idxy() { dump >/dev/null; python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try: r = ET.parse(sys.argv[1]).getroot()
except Exception: sys.exit(0)
for n in r.iter("node"):
    if n.get("resource-id", "").endswith(":id/" + sys.argv[2]):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
}
open_drawer() {
    drawer_up && return 0
    if [ -z "$ADDED" ]; then
        ADDED=1
        # a title from the Text tool: tapped by its label where it shows (tablet), else swipe the tool row along
        # (a phone shows only the first tools); a short swipe can read as a tap, so swipe far and slow
        local row=$(idxy faditor_tools_row) ok=0
        for i in 1 2 3 4 5 6; do
            has "Add Asset" && { key KEYCODE_BACK; settle 2; }
            tap_text "=Text" >/dev/null 2>&1 && { ok=1; break; }
            [ -n "$row" ] || row=$(idxy faditor_tools_row)
            [ -n "$row" ] && { set -- $row; adb shell input swipe $(( $1 * 17 / 10 )) $2 $(( $1 * 3 / 10 )) $2 800; settle 3; }
        done
        [ "$ok" = 1 ] || { shot no_text_tool; return 1; }
        settle 5
        adb shell input text "Drawer"; settle 2
        shot text_typing
        # end the typing (a blinking cursor never lets the screen list be read): Back hides the keyboard, Back again
        # closes the typing drawer; the title stays
        key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 4
        shot text_done
    fi
    # the title sits in the middle of the picture: a double-tap there opens its drawer (not typing)
    local c=$(idxy player_container)
    [ -n "$c" ] || return 1
    adb shell "input tap $c & sleep 0.12; input tap $c"; settle 5
    drawer_up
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
MARKS = {"Outline", "Glow", "+ Save look", "Save look"}
anchor = next((n for n in nodes if (n.get("text") or n.get("content-desc") or "").strip() in MARKS), None)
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
