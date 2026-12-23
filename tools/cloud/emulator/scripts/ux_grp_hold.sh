# UX-GRP-d (the owner's picks A1 B1 F3 G2, 12-23): a hold picks, a sweep adds, a held empty spot draws a box, After, the pile.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-hold
seed_project $P "TEST hold" "$(pick_timeline 0)"
park $P
START="ABCD s=6200 t2=3500 t3=6500"
undo() { tap_text btn_undo >/dev/null 2>&1; settle 3; }
place() { timeline_box; find_film; TY=$((FILM_Y - 118)); SY=$((FILM_Y + 170)); EX=$((TL + 220)); }
# hold_then <x1> <y1> <x2> <y2> [shot]: rest 0.8 s, then go there in six steps, take a picture, and lift
hold_then() {
    local i s="input motionevent DOWN $1 $2; sleep 0.8"
    for i in 1 2 3 4 5 6; do s="$s; input motionevent MOVE $(($1 + ($3 - $1) * i / 6)) $(($2 + ($4 - $2) * i / 6))"; done
    adb shell "$s"; [ -n "${5:-}" ] && shot "$5"; adb shell "input motionevent UP $3 $4"; settle 2
}
place; shot open

# 1. hold one, slide over two more (the film between them stays out), drag: three move as one, one Undo
hold "$X_B" $TY 700; settle 2; shot held
check "a hold picks the title" "$(picked)" "1 picked"
check "and moves nothing" "$(state $P)" "$START"
swipe "$X_C" $TY $((X_C - 20)) $SY 900; settle 2; shot swept
check "a slide adds the title and the sound it crosses" "$(picked)" "3 picked"
mid_shot dragging_three "$X_B" $TY $((X_B + 150)) $TY; shot moved_three
S1="$(state $P)"; echo "moved: $S1"
echo "$S1" | python3 -c '
import re, sys
g = re.search(r"^ABCD s=(\d+) t2=(\d+) t3=(\d+)", sys.stdin.read()); d = int(g[2]) - 3500 if g else 0
print("VERDICT PASS" if d > 300 and int(g[1]) == 6200 + d and int(g[3]) == 6500 + d else "VERDICT FAIL", "three slid by one same amount, the film stayed")'
undo; check "one Undo" "$(state $P)" "$START"

# 2. nothing to leave
place; tap $EX $TY; settle 1; check "a tap on an empty spot ends it" "$(picked)" ""
hold "$X_B" $TY 700; settle 1; tap "$X_B" $TY; settle 1; check "letting go of the last one ends it" "$(picked)" ""
hold $EX $TY 900; settle 1; check "an empty spot held and let go picks nothing" "$(picked)" ""
swipe $EX $TY $((EX - 90)) $TY 500; settle 2; check "a plain swipe there picks nothing" "$(picked)" ""
park $P; place

# 3. hold an empty spot, sweep a box
hold_then $EX $((TY - 20)) $((X_C + 40)) $((TY + 20)) boxing; shot boxed
check "the box takes both titles" "$(picked)" "2 picked"
tap $EX $TY; settle 1

# 4. After, by the thumb
hold "$X_B" $TY 700; settle 1; tap_text "Pick everything after" >/dev/null; settle 2; shot after
check "After picks C, D, the title and the sound" "$(picked)" "4 picked"
mid_shot after_dragging "$X_C" "$FILM_Y" $((X_C + 180)) "$FILM_Y"; shot after_moved
S2="$(state $P)"; echo "after: $S2"
echo "$S2" | python3 -c '
import re, sys
g = re.search(r"^AB gap(\d+) CD s=(\d+) t2=3500 t3=(\d+)", sys.stdin.read())
ok = g and int(g[1]) > 300 and int(g[2]) == 6200 + int(g[1]) and int(g[3]) == 6500 + int(g[1])
print("VERDICT PASS" if ok else "VERDICT FAIL", "After opens a gap and everything goes with it")'
undo; check "one Undo again" "$(state $P)" "$START"
place; tap $EX $TY; settle 1; [ -z "$(picked)" ] || key 4

# 5. a film clip: a hold picks it; while picking, a held title moves alone
place; hold "$X_C" "$FILM_Y" 700; settle 2; shot clip_held; check "a hold picks a film clip" "$(picked)" "1 picked"
hold_then "$X_B" $TY $((X_B + 120)) $TY; S3="$(state $P)"; echo "held and dragged while picking: $S3"
echo "$S3" | grep -qE "^ABCD s=6200 t2=(3[6-9]|[4-9])[0-9]+ t3=6500" && pass "a held title moves alone" || fail "a held title moves alone"
undo; [ -n "$(picked)" ] && { key 4; settle 1; }

# 6. the pile
Q=TEST-pile
seed_project $Q "TEST pile" "$(pick_timeline 0 pile)"
park $Q
read -r VL VT VR VB <<< "$(bounds player_container)"
CX=$(((VL + VR) / 2)); PY=$((VT + (VB - VT) * 30 / 100))
rows() { listing "$1" 80 | grep -ciE "Close the list" || true; }
hold $CX $PY 700; settle 2; shot pile; check "a hold on the picture lists what is there" "$(rows pile)" "1"
tap_text "=UNDER" >/dev/null; settle 3; shot pile_under; check "a tap there chooses and closes" "$(rows pile_under)" "0"
park $Q; hold_then $CX $PY $CX $((PY + 125)) pile_sliding; shot pile_slid
check "sliding to one and letting go chooses it" "$(rows pile_slid)" "0"
echo "places: $(places $Q)"
park $Q; hold $CX $((VT + (VB - VT) * 80 / 100)) 700; settle 2; shot pile_none; check "over the film alone no list" "$(rows pile_none)" "0"

# 7. the old way back: hold opens the drawer
park $Q; hold_text btn_select_mode 900; settle 2; shot settings; tap_text "Opens its drawer" >/dev/null; settle 1; key 4; settle 2
place; hold "$X_B" $TY 800; settle 3; shot hold_drawer; check "with the old setting a hold picks nothing" "$(picked)" ""
park $Q; hold_text btn_select_mode 900; settle 2; tap_text "Picks it" >/dev/null; settle 1; key 4; settle 1
no_crash
echo "script done"
