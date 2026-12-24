# UI-TOPBAR, the tablet half: with the top bar's five controls moved into the play row (every case but an upright
# phone), a Studio drawer that opens as a side panel must not cover them, and must start below the status bar.
# A blank audio project, the Text tool adds a title; two Backs end typing , a
# double-tap on the title opens its drawer (no file and no folder needed: the API 33 images skip the folder step with the picker off); each turn of the screen is
# measured from the app's view tree (dumpsys): the drawer's box (the panel holding its Outline row), the five controls by their ids.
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
    tap_text "Record, or bring in a sound" >/dev/null 2>&1 && { blank=1; break; }
    tap_text "Start one" >/dev/null 2>&1 || tap_text "New project" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
    settle 4
done
[ "$blank" = 1 ] || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; exit 1; }
settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done

# The app's view tree from dumpsys (uiautomator never returns while the text drawer is up: something keeps moving)
vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
# idxy <id>: the centre of the view with that id
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
open_drawer() {
    drawer_up && return 0
    if [ -z "$ADDED" ]; then
        ADDED=1
        # a title from the Text tool: tapped by its label where it shows (tablet), else swipe the tool row along
        # (a phone shows only the first tools); a short swipe can read as a tap, so swipe far and slow
        local row=$(idxy faditor_tools_scroll) ok=0
        for i in 1 2 3 4 5 6; do
            has "Add media" && { key KEYCODE_BACK; settle 2; }
            tap_text "=Text" >/dev/null 2>&1 && { ok=1; break; }
            [ -n "$row" ] || row=$(idxy faditor_tools_scroll)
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

# measure <label>: one VERDICT line per rule, from the view tree
measure() {
    local label="$1"
    vt "$label"
    python3 - /tmp/top.txt "$label" "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[3])
import viewtree
path, label = sys.argv[1], sys.argv[2]
vs = [v for v in viewtree.views(path) if v["vis"]]
def first(pred):
    return next((v["box"] for v in vs if pred(v) and v["box"][2] > v["box"][0] and v["box"][3] > v["box"][1]), None)
root = first(lambda v: v["id"] == "editor_root") or first(lambda v: True)
W, H = root[2], root[3]
panel = first(lambda v: v["cls"].endswith("ObjectDrawer"))
print("INFO %s window %dx%d, drawer %s" % (label, W, H, panel))
if panel is None:
    print("VERDICT FAIL %s setup: the drawer is not open" % label); sys.exit(0)
if panel[2] - panel[0] >= 0.6 * W:
    print("INFO %s the drawer drops across the window here (not a side panel); nothing to check" % label); sys.exit(0)
print("VERDICT PASS %s side: a side panel %d px wide" % (label, panel[2] - panel[0]))
bar = first(lambda v: v["id"] == "editor_top_bar")
top_ok = bar is None or panel[1] >= bar[3]
print("VERDICT %s %s top: drawer top %d, empty top bar ends %s" % ("PASS" if top_ok else "FAIL", label, panel[1], bar[3] if bar else "n/a"))
ids = {"btn_close": "Back", "btn_asset_browser": "pin", "editor_title": "title", "btn_export": "Export", "btn_ai_assistant": "Joybot"}
bad, missing = [], []
for rid, name in ids.items():
    b = first(lambda v, rid=rid: v["id"] == rid)
    if b is None: missing.append(name); continue
    print("INFO %s %s %s" % (label, name, b))
    if not (b[2] <= panel[0] or b[0] >= panel[2] or b[3] <= panel[1] or b[1] >= panel[3]):
        bad.append("%s %s" % (name, b))
if bad: print("VERDICT FAIL %s controls: under the drawer: %s" % (label, "; ".join(bad)))
elif missing: print("VERDICT FAIL %s controls: not shown: %s" % (label, ", ".join(missing)))
else: print("VERDICT PASS %s controls: all five outside the drawer" % label)
PY
}

for r in 0 1; do
    adb shell settings put system user_rotation $r; settle 6
    if ! open_drawer; then shot "rot${r}_no_drawer"; vt "rot${r}_no_drawer"; echo "VERDICT FAIL rot$r setup: drawer did not open"; continue; fi
    settle 2
    shot "rot${r}_drawer"; measure "rot$r"
done
adb shell settings put system user_rotation 0; settle 4
echo "script done"
