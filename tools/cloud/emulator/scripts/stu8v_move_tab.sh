# STU-8v: pictures of the merged Move tab (Lane / Time / Line up) for the owner's side-by-side look against the options
# page (tasks/design/UI-Studio-Move-drawer-options.html). A picture project; the picture's drawer on its Move tab; then a
# title added as a second object, its drawer's Move tab (the "To <name>" chip finds the picture), after pressing
# Up, in front, and after Start here. Controls are found by text or description from dumps; the drawer and the
# picture's middle are read from the app's view tree.
. "$HERE_LIB/lib_app.sh"

has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }

# open_drawer: the selected object's drawer, by a double-tap in the picture's middle, else a hold there
open_drawer() {
    drawer_up && return 0
    local c=$(idxy player_container)
    [ -n "$c" ] || return 1
    adb shell "input tap $c & sleep 0.12; input tap $c"; settle 5
    drawer_up && return 0
    set -- $c; hold "$1" "$2" 1100; settle 4
    drawer_up
}

# move_tab <label>: tap the drawer's Move tab and take the picture
move_tab() {
    tap_text "=Move" >/dev/null 2>&1 || tap_text "Move" >/dev/null 2>&1 || echo "no Move tab needle ($1)"
    settle 3
    shot "$1"
    dump "$1"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "lane|start|end|full|line|centre|To |Nothing" | head -20
}

seed_picture_project || echo "seed_picture_project stopped early"
settle 3
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot picture_project

if open_drawer; then move_tab move_picture; else shot no_picture_drawer; echo "the picture's drawer did not open"; fi

# a second object: a title from the Text tool (swipe the tool row along until it shows)
key KEYCODE_BACK; settle 3
row=$(idxy faditor_tools_scroll); ok=0
for i in 1 2 3 4 5 6; do
    has "Add Asset" && { key KEYCODE_BACK; settle 2; }
    tap_text "=Text" >/dev/null 2>&1 && { ok=1; break; }
    [ -n "$row" ] || row=$(idxy faditor_tools_scroll)
    [ -n "$row" ] && { set -- $row; adb shell input swipe $(( $1 * 17 / 10 )) $2 $(( $1 * 3 / 10 )) $2 800; settle 3; }
done
if [ "$ok" = 1 ]; then
    settle 5
    adb shell input text "Title"; settle 2
    key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 4
    shot title_added
    if open_drawer; then
        move_tab move_title
        tap_text "Up, in front" >/dev/null 2>&1 || echo "no Up, in front button"
        settle 3; shot after_up_in_front; dump after_up
        tap_text "Start here" >/dev/null 2>&1 || echo "no Start here button"
        settle 3; shot after_start_here; dump after_start
    else
        shot no_title_drawer; echo "the title's drawer did not open"
    fi
else
    shot no_text_tool; echo "the Text tool was not found"
fi

adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
echo "script done"
