# STU-8v: the Move tab with SEVERAL objects on the timeline: the seeded picture plus a title that overlaps it in time.
# Lane buttons (hop over / new lane), Start here, Full length twice, and Line up End after cycling the "To ..." chip.
# Each press: a picture (the toast shows for ~2 s) and a dump; the undo counter is read from the dump.
. "$HERE_LIB/lib_app.sh"

vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
lst() { python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "$1" | head -${2:-12}; }
undo_n() { python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "undo_count" | head -1; }

open_drawer() {
    drawer_up && return 0
    local c=$(idxy player_container)
    [ -n "$c" ] || return 1
    adb shell "input tap $c & sleep 0.12; input tap $c"; settle 5
    drawer_up && return 0
    set -- $c; hold "$1" "$2" 1100; settle 4
    drawer_up
}

move_tab() {
    local i
    for i in 1 2 3; do
        tap_text "=Move" >/dev/null 2>&1 && break
        local xy=$(python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
ns = uia.nodes(sys.argv[1])
a = uia.match(ns, "=Effects") or uia.match(ns, "=Chroma key")
b = uia.match(ns, "=Transform") or uia.match(ns, "=Paint")
if a and b: print(a[0]["cx"], a[0]["cy"], b[0]["b"][0] + 4, a[0]["cy"])
PY
)
        [ -n "$xy" ] || { echo "no tab strip found"; break; }
        set -- $xy; swipe "$1" "$2" "$3" "$4" 600; settle 2
    done
    settle 3
}

# step <needle> <label>: press a Move tab button, picture 1 s later (toast), then a dump with the undo counter
step() {
    tap_text "$1" >/dev/null 2>&1 || echo "NO BUTTON '$1' ($2)"
    settle 1; shot "$2"
    settle 2; dump "$2"
    echo "== $2: $(undo_n)"; lst "To |Nothing|lane|=Move" 6
}
# undo: the undo arrow, picture, counter
undo() {
    tap_text "=Undo" >/dev/null 2>&1 || tap_text "btn_undo" >/dev/null 2>&1 || echo "NO UNDO"
    settle 1; shot "$1"; settle 1; dump "$1"; echo "== $1: $(undo_n)"
}
# snap <label>: picture + dump + list
snap() { settle 1; shot "$1"; dump "$1"; echo "== $1: $(undo_n)"; lst "To |Nothing|lane|=Move|Add|Hi" 10; }

seed_picture_project || echo "seed_picture_project stopped early"
settle 3
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
snap picture_project

# 1. close the picture's drawer if open, deselect, add a title
if has "=Close"; then tap_text "=Close" >/dev/null 2>&1; settle 2; fi
snap before_add
# deselect: tapping the film clip (second lane, under the grab bar) selects it (run 50416303059), tapping it again lets go
gbb=$(python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
g = uia.match(uia.nodes(sys.argv[1]), "timeline_grab_bar")
if g: print(g[0]["b"][3])
PY
)
for k in 1 2 3; do
    has "=Add" && break
    tap 650 $(( ${gbb:-1621} + 395 )); settle 2
    snap after_film_tap_$k
done
tap_text "=Add" >/dev/null 2>&1; settle 3
snap add_menu
tap_text "Add text" >/dev/null 2>&1 || tap_text "=Text" >/dev/null 2>&1 || tap_text "Title" >/dev/null 2>&1 || echo "NO TEXT ENTRY"
settle 3
snap after_add_text
# a text prompt: type a word and confirm
if has "EditText"; then
    adb shell input text "Hello"; settle 1
    snap typed
    tap_text "=OK" >/dev/null 2>&1 || tap_text "=Done" >/dev/null 2>&1 || tap_text "=Add" >/dev/null 2>&1 || tap_text "Save" >/dev/null 2>&1
    settle 3
    snap after_confirm
fi

# 2. the Move tab of whichever object is selected now
open_drawer || echo "NO DRAWER"
move_tab
snap move_object_a
step "New lane below:" after_new_lane_below
step "Down, behind:" after_down_behind
undo after_undo_down
step "Up, in front:" after_up_in_front
undo after_undo_up

# 3. the playhead to another time (the time ruler under the overview strip), Start here, undo
dump >/dev/null
rt=$(python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
ns = uia.nodes(sys.argv[1])
g = uia.match(ns, "timeline_grab_bar")
if g: print(900, g[0]["b"][3] + 165)
PY
)
echo "ruler tap: $rt"
[ -n "$rt" ] && { set -- $rt; tap "$1" "$2"; }
settle 2; snap playhead_moved
step "Start here: " after_start_here
undo after_undo_start

# 4. Full length twice
step "Full length:" after_full_length_1
step "Full length:" after_full_length_2

# 5. cycle the chip, then Line up End
tap_text "To " >/dev/null 2>&1 || echo "NO CHIP"
settle 1; snap after_chip_cycle
step "Line its end up" after_line_up_end
step "Line its start up" after_line_up_start

adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
echo "script done"
