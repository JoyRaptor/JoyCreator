# UX-GRP-f (the owner's pick C3, 12-23): hold one thing, drag it onto another, wait for the yellow light, let go: they
# are kept together and nothing moved. Passing over does nothing; so does moving off again.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-drop
seed_project $P "TEST drop" "$(pick_timeline 0)"
park $P
START="ABCD s=6200 t2=3500 t3=6500"
place() { timeline_box; find_film; TY=$((FILM_Y - 118)); SY=$((FILM_Y + 170)); EX=$((TL + 220)); }
groups() {
    settle 2; project_json "$1" > /tmp/g.json
    python3 -c '
import json
t = json.load(open("/tmp/g.json"))["timeline"]
print(" | ".join("+".join(sorted(m["id"][5:] for m in g["members"])) for g in t.get("linkGroups", [])) or "none")'
}
undo() { tap_text btn_undo >/dev/null 2>&1; settle 3; }
# drop <x1> <y1> <x2> <y2> <rest s> <shot> [x3 y3]: hold 0.8 s, go there, rest, picture, (go on), let go
drop() {
    local i s="input motionevent DOWN $1 $2; sleep 0.8" x=$3 y=$4
    for i in 1 2 3 4 5 6; do s="$s; input motionevent MOVE $(($1 + ($3 - $1) * i / 6)) $(($2 + ($4 - $2) * i / 6))"; done
    adb shell "$s; sleep $5"; shot "$6"
    [ -z "${7:-}" ] || { x=$7; y=$8; adb shell "input motionevent MOVE $x $y; sleep 0.1; input motionevent MOVE $x $y"; }
    adb shell "input motionevent UP $x $y"; settle 2
}
place
# 1. onto the sound: joined, and back in its place
drop "$X_B" $TY "$X_C" $SY 1 lit; shot joined
check "they are kept together" "$(groups $P)" "s+t2"; check "nothing moved" "$(state $P)" "$START"
check "and both are picked" "$(picked)" "2 picked"
undo; check "one Undo frees them" "$(groups $P)" "none"; check "and nothing moved" "$(state $P)" "$START"
place; [ -z "$(picked)" ] || { tap $EX $TY; settle 1; }
# 2. off again before letting go: an ordinary drag of a title, nothing joined
place; drop "$X_B" $TY "$X_C" $SY 1 lit_then_off "$X_C" $TY; shot moved_on
check "moved off again: not joined" "$(groups $P)" "none"
undo; check "Undo" "$(state $P)" "$START"
# 3. onto a film clip
place; [ -z "$(picked)" ] || { tap $EX $TY; settle 1; }
place; drop "$X_B" $TY "$X_C" "$FILM_Y" 1 lit_film; shot joined_film
check "kept together with the film clip" "$(groups $P)" "C+t2"; check "nothing moved" "$(state $P)" "$START"
# 4. and the film clip takes it along
place; tap $EX $TY; settle 1; hold "$X_C" "$FILM_Y" 700; settle 1; shot both; check "a hold on the clip picks both" "$(picked)" "2 picked"
tap $EX $TY; settle 1
# 5. the film is different (owner, STU-8c): held still and then slid sideways it goes on scrubbing, nothing is picked or moved
place; undo; place; [ -z "$(picked)" ] || { tap $EX $TY; settle 1; }
drop "$X_C" "$FILM_Y" $((X_C - 330)) "$FILM_Y" 0.2 film_scrubs
check "holding the film and sliding sideways moves nothing" "$(state $P)" "$START"; check "and picks nothing" "$(picked)" ""
no_crash
echo "script done"
