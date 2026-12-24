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

# tab_xy <desc>: the centre of a clickable drawer tab with that exact description (the strip is at the top, y < 100)
tab_xy() {
    python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.nodes(sys.argv[1]):
    if n["desc"] == sys.argv[3] and n["click"] and n["cy"] < 100 and n["b"][2] <= 1080 and n["b"][0] >= 0:
        print(n["cx"], n["cy"]); break
PY
}

# move_tab: tap the drawer's Move TAB (a description inside the strip; the toolbar's own "Move" tool has no bounds and
# must not be hit), swiping the strip along until it shows
move_tab() {
    local i xy
    for i in 1 2 3 4; do
        dump >/dev/null
        xy=$(tab_xy "Move")
        if [ -n "$xy" ]; then set -- $xy; tap "$1" "$2"; settle 3; return 0; fi
        xy=$(tab_xy "Effects"); [ -n "$xy" ] || xy=$(tab_xy "Green screen"); [ -n "$xy" ] || xy="700 37"
        set -- $xy; swipe "$1" "$2" $(( $1 - 380 )) "$2" 500; settle 2
    done
    echo "NO MOVE TAB"; return 1
}
# ensure_move: the Move tab is up (reopen the selected object's drawer if an undo closed it)
ensure_move() {
    has "Full length:" && return 0
    open_drawer || echo "NO DRAWER (ensure_move)"
    move_tab
}

LASTOK=0
# step <needle> <label>: press a Move tab button, picture 1 s later (toast), then a dump with the undo counter
step() {
    ensure_move
    LASTOK=1
    tap_text "$1" >/dev/null 2>&1 || { echo "NO BUTTON '$1' ($2)"; LASTOK=0; }
    settle 1; shot "$2"
    settle 2; dump "$2"
    echo "== $2: $(undo_n)"; lst "To |Nothing|lane|=Move" 6
}
# undo: the undo arrow (only after a press that happened), picture, counter
undo() {
    [ "$LASTOK" = 1 ] || { echo "skip $1: the press before it did not happen"; return 0; }
    tap_text "btn_undo" >/dev/null 2>&1 || echo "NO UNDO"
    settle 1; shot "$1"; settle 1; dump "$1"; echo "== $1: $(undo_n)"
}

# snap <label>: picture + dump + list
snap() { settle 1; shot "$1"; dump "$1"; echo "== $1: $(undo_n)"; lst "To |Nothing|lane|=Move|Add|Hi" 10; }

# add_picture <label>: the Add tool's "Add image" > Files > joy_test_pic, exactly as seed_picture_project does it.
# The tool row is swiped along until the Add tool (tool_add_asset, tapped by its resource id) is in the dump.
add_picture() {
    local k
    for k in 1 2 3 4 5; do
        has "tool_add_asset" && break
        swipe 900 2112 120 2112 400; settle 1
    done
    tap_text "tool_add_asset" >/dev/null 2>&1 || tap_text "=Add" >/dev/null 2>&1 || echo "NO ADD TOOL ($1)"
    settle 3; snap "$1_add_menu"; lst "." 40
    tap_text "Add image" >/dev/null 2>&1 || echo "NO Add image ($1)"; settle 3
    tap_text "=Files" >/dev/null 2>&1 || tap_text "Image as new layer" >/dev/null 2>&1 || { snap "$1_no_files"; return 1; }
    settle 5
    dump >/dev/null
    if ! has "joy_test_pic"; then
        tap_text "Show roots" >/dev/null 2>&1; settle 2
        tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
    fi
    tap_text "joy_test_pic" >/dev/null 2>&1 || { snap "$1_png_not_found"; return 1; }
    settle 8
    snap "$1_added"
}

# a Joy Creator folder first (the first-run gate), then a blank audio project, as doc_studio.sh does it
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true
make_test_png /tmp/joy_test_pic.png
adb push /tmp/joy_test_pic.png /sdcard/Download/joy_test_pic.png >/dev/null
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
has "Start one" || has "=New" || { launch_app; settle 8; }
snap lobby
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1 || { snap seed_no_blank; echo "no Blank audio project"; }
settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
snap blank_project
tap_text "=Add" >/dev/null 2>&1; settle 3
tap_text "Add image" >/dev/null 2>&1; settle 3
tap_text "=Files" >/dev/null 2>&1 || tap_text "Image as new layer" >/dev/null 2>&1 || snap no_files_first
settle 5
dump >/dev/null
if ! has "joy_test_pic"; then
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
fi
tap_text "joy_test_pic" >/dev/null 2>&1 || { snap first_png_not_found; echo "first picture not found"; }
settle 8
snap picture_one

# 1. the second object: another picture, added with the picture selected (the Add tool is further along the tool row)
add_picture second || echo "second picture stopped early"
snap two_pictures

# 2. the Move tab of the selected picture (the second one, in the top lane); the two pictures sit on two lanes already
open_drawer || echo "NO DRAWER"
move_tab
snap move_object_a
# Down, behind: hops under the other picture (or lands in a free lane); then undo once
step "Down, behind:" after_down_behind
undo after_undo_down
# New lane above, then Up, in front on it
step "New lane above:" after_new_lane_above
undo after_undo_new_lane_above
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
ensure_move
tap_text "›" >/dev/null 2>&1 || echo "NO CHIP"
settle 1; snap after_chip_cycle
step "Line its end up" after_line_up_end
step "Line its start up" after_line_up_start

adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
echo "script done"
