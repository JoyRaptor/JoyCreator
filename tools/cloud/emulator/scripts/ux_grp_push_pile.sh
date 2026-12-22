# UX-GRP-b and c: the push tab beside the playhead's time, and the pile (what lies under a finger on the picture).
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-push
seed_project $P "TEST push" "$(pick_timeline 0 pile)"
park $P
START="ABCD s=6200 t2=3500 t3=6500 u1=3500"
undo() { tap_text btn_undo >/dev/null 2>&1; settle 3; }

# the tab sits just right of the time chip: find the chip by its solid colour at the middle of the timeline
find_tab() {
    adb exec-out screencap -p > /tmp/tab.png
    python3 - "$TL" "$TT" "$TR" "$TB" > /tmp/tab.env <<'PY'
import sys
from PIL import Image
l, t, r, b = map(int, sys.argv[1:5])
im = Image.open("/tmp/tab.png").convert("RGB"); px = im.load()
mid = (l + r) // 2
sat = lambda p: max(p) - min(p) > 80 and max(p) > 150
best = None; tall = 0
for y in range(t, min(t + 220, im.height)):
    run = [x for x in range(mid - 104, mid + 105) if sat(px[x, y])]
    # the chip stands alone round the middle; the mini-map's blocks run on past it
    if len(run) > 40 and not sat(px[mid - 120, y]) and not sat(px[mid + 120, y]) and min(run) > mid - 100 and max(run) < mid + 100:
        tall += 1
        if tall == 1: first = (y, max(run))
        if tall == 16: best = first; break
    else: tall = 0
if best: print("TAB_X=%d; TAB_Y=%d; echo 'chip top %d right %d'" % (best[1] + 48, best[0] + 20, best[0], best[1]))
else: print("TAB_X=; TAB_Y=; echo 'no time chip found'")
PY
    . /tmp/tab.env
}

# 1. the playhead in B: C, D, THREE and the sound slide; B, TWO and UNDER stay
timeline_box; find_tab; shot tab
[ -n "${TAB_X:-}" ] || { fail "the push tab was not found"; exit 1; }
tap "$TAB_X" "$TAB_Y"; sleep 0.5; shot tab_tapped; settle 4
check "a tap moves nothing" "$(state $P)" "$START"
mid_shot pushing "$TAB_X" "$TAB_Y" $((TAB_X + 220)) "$TAB_Y"; shot pushed
S1="$(state $P)"; echo "pushed: $S1"
echo "$S1" | python3 -c '
import re, sys
s = sys.stdin.read()
g = re.search(r"^AB gap(\d+) CD s=(\d+) t2=3500 t3=(\d+) u1=3500", s)
ok = g and int(g[1]) > 300 and int(g[2]) == 6200 + int(g[1]) and int(g[3]) == 6500 + int(g[1])
print("VERDICT PASS" if ok else "VERDICT FAIL", "everything after the playhead slid by one same amount")'
undo; check "one Undo" "$(state $P)" "$START"; shot push_undone
tap_text btn_redo >/dev/null 2>&1; settle 3; check "Redo" "$(state $P)" "$S1"
# pull back: the gap closes and stops at B
timeline_box; find_tab
mid_shot pulling "$TAB_X" "$TAB_Y" 20 "$TAB_Y"; shot pulled
check "pulling back closes the gap and stops" "$(state $P)" "$START"
# a finger that rests on the tab moves nothing
timeline_box; find_tab
adb shell input swipe "$TAB_X" "$TAB_Y" "$TAB_X" "$TAB_Y" 1500; settle 2
check "resting on the tab moves nothing" "$(state $P)" "$START"

# 2. the pile: two titles on top of each other, over the film
read -r VL VT VR VB <<< "$(bounds player_container)"; echo "picture: $VL $VT $VR $VB"
CX=$(((VL + VR) / 2)); TY=$((VT + (VB - VT) * 30 / 100))
# The chip stays four seconds and reading the screen takes about as long: tap it by its place, 28 dp right of the finger.
chip() { tap $CX $TY; sleep 1; [ -n "${1:-}" ] && shot "$1"; tap $((CX + 115)) $TY; settle 1; }
row() { tap_text "=$1" >/dev/null || fail "the list has no $1"; settle 2; }
rows() { listing "$1" 80 | grep -ciE "Close the list" || true; }
chip pile_chip; shot pile_open
check "the chip opens the list" "$(rows pile_open)" "1"
listing pile_open 80 | grep -E "TWO|UNDER|TEST|Clip" || true
row UNDER; settle 3; shot pile_chosen_under
check "choosing closes it" "$(rows pile_chosen)" "0"
park $P
chip; key 4; settle 1; shot pile_back; check "Back closes the list" "$(rows pile_back)" "0"
studio_front && pass "and stays in Studio" || fail "Back left Studio"
park $P
# a single thing over the film brings no chip
tap_text btn_select_mode >/dev/null; settle 2; chip pile_while_picking
shot pile_picking_open; row UNDER; shot pile_picking_toggled; key 4; settle 1; echo "picked: $(picked)"
back $P; [ -n "$(picked)" ] && back $P
no_crash
echo "script done"
