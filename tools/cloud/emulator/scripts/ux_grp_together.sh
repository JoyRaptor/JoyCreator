# UX-GRP-e (the owner's picks C3 D1 E1, 12-23): Together joins without moving anything, a tap picks the group, tap again
# picks one, the coloured tie and its dot, on the timeline and on the picture; an old timing link opens as it.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
place() { timeline_box; find_film; TY=$((FILM_Y - 118)); SY=$((FILM_Y + 170)); EX=$((TL + 220)); }
# groups <project>: who is kept together, from the saved project
groups() {
    settle 5; project_json "$1" > /tmp/g.json   # the editor saves about 3 s after an edit
    python3 -c '
import json
t = json.load(open("/tmp/g.json"))["timeline"]
print(" | ".join("+".join(sorted(m["id"][5:] for m in g["members"])) for g in t.get("linkGroups", [])) or "none")'
}
undo() { tap_text btn_undo >/dev/null 2>&1; settle 3; }
# both <state> <shift from>: did TWO and the sound go equally far, and nothing else move
both() { echo "$1" | python3 -c '
import re, sys
g = re.search(r"^ABCD s=(\d+) t2=(\d+) t3=6500", sys.stdin.read()); d = int(g[2]) - 3500 if g else 0
print("VERDICT PASS" if abs(d) > 300 and int(g[1]) == 6200 + d else "VERDICT FAIL", sys.argv[1])' "$2"; }

P=TEST-tog
seed_project $P "TEST together" "$(pick_timeline 0)"
park $P; place
START="ABCD s=6200 t2=3500 t3=6500"

# 1. the button
hold "$X_B" $TY 700; settle 1; shot one_picked
swipe "$X_C" $((SY - 6)) $((X_C + 24)) $SY 500; settle 1; check "a title and a sound" "$(picked)" "2 picked"
tap_text "Keep these together" >/dev/null; hdump
grep "Together now" /tmp/ui.xml | grep -q 'text="Together now[^>]*bounds="\[0,0\]\[0,0\]"' && hdump   # not laid out yet
shot joined
python3 - <<'PY'
import re
t = open("/tmp/ui.xml", encoding="utf-8", errors="replace").read()
def box(p):
    for n in re.findall(r"<node[^>]*>", t):
        if re.search(p, n):
            b = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', n)
            if b: return list(map(int, b.groups()))
note, row = box("Together now"), box("dialogkit_keep_clear")
print("  note", note, "buttons", row)
print("VERDICT PASS" if note and row and note[3] > 0 and note[3] <= row[1] else "VERDICT FAIL", "the note is above the buttons")
PY
check "they are kept together" "$(groups $P)" "s+t2"; check "and nothing moved" "$(state $P)" "$START"
has "Kept together. Tap to free them" && pass "the button is lit" || fail "the button is lit"
tap $EX $TY; settle 2; shot tie; check "stepped out" "$(picked)" ""

# 2. an ordinary tap picks both; they move as one; one Undo
tap "$X_B" $TY; settle 2; shot tapped; check "a tap on one picks both" "$(picked)" "2 picked"
mid_shot dragging "$X_B" $TY $((X_B + 140)) $TY; S="$(state $P)"; echo "moved: $S"; both "$S" "both went equally far"
undo; check "one Undo" "$(state $P)" "$START"; check "still together" "$(groups $P)" "s+t2"

# 3. tap again: that one; it moves alone; once more: it is opened
place; [ -n "$(picked)" ] || tap "$X_B" $TY; settle 1
tap "$X_B" $TY; settle 1; shot one_of_them; check "tap again picks that one" "$(picked)" "1 picked"
has "Take it out of its group" && pass "Take out is there" || fail "Take out is there"
swipe "$X_B" $TY $((X_B + 120)) $TY 1200; settle 2; S="$(state $P)"; echo "alone: $S"
echo "$S" | grep -qE "^ABCD s=6200 t2=(3[6-9]|[4-9])[0-9]+ t3=6500" && pass "it moves alone" || fail "it moves alone"
undo; check "one Undo again" "$(state $P)" "$START"
place; tap "$X_B" $TY; settle 2; shot opened; check "once more: it is open, picking is over" "$(picked)" ""
tap $EX $TY; settle 2

# 4. the tie's dot: 8 dp before the first of them
place; tap $((L_B + 33)) $TY; settle 2; shot dot; check "the dot picks both" "$(picked)" "2 picked"

# 5. take out, free, and back with Undo
tap "$X_B" $TY; settle 1; tap_text "Take it out of its group" >/dev/null; settle 1; check "taken out: no group is left" "$(groups $P)" "none"
undo; check "Undo ties them again" "$(groups $P)" "s+t2"
place; [ -z "$(picked)" ] || { tap $EX $TY; settle 1; }
tap "$X_B" $TY; settle 1; tap_text "Kept together. Tap to free them" >/dev/null; settle 1; shot freed
check "freed" "$(groups $P)" "none"; check "nothing moved" "$(state $P)" "$START"

# 6. on the picture: two titles that lie apart
Q=TEST-togpic
seed_project $Q "TEST together picture" "$(pick_timeline 0 pile | python3 -c '
import json, sys
t = json.load(sys.stdin)
for o in t["textOverlays"]:
    if o["text"] == "UNDER": o["centerY"] = 0.6
t["linkGroups"] = [dict(id="TEST-old", properties=["TIME"], members=[dict(kind="textOverlay", id="TEST-t2"), dict(kind="textOverlay", id="TEST-u1")])]
print(json.dumps(t))')"
park $Q; shot old_link
read -r VL VT VR VB <<< "$(bounds player_container)"
CX=$(((VL + VR) / 2)); PY=$((VT + (VB - VT) * 30 / 100))
tap $CX $PY; settle 2; shot picture_tapped; check "an old timing link opens as Together: a tap on the picture picks both" "$(picked)" "2 picked"
adb shell input swipe $CX $PY $((CX + 60)) $((PY + 40)) 1200; settle 2; shot picture_moved
echo "places: $(places $Q)"
places $Q | python3 -c '
import re, sys
p = {k: (float(x), float(y)) for k, x, y in re.findall(r"(\w+)=([\d.]+),([\d.]+)", sys.stdin.read())}
a, b = p["t2"], p["u1"]
print("VERDICT PASS" if a[0] > .53 and abs(a[0] - b[0]) < .015 and abs(b[1] - a[1] - .3) < .015 else "VERDICT FAIL", "both moved on the picture")'
undo
places $Q | grep -q "t2=0.50,0.30.*u1=0.50,0.60" && pass "one Undo puts both back" || fail "one Undo puts both back: $(places $Q)"
key 4; settle 2
# a drag that begins on one of them, nothing picked before
adb shell input swipe $CX $PY $((CX + 60)) $((PY + 40)) 1200; settle 2; shot picture_first_drag
places $Q | python3 -c '
import re, sys
p = {k: (float(x), float(y)) for k, x, y in re.findall(r"(\w+)=([\d.]+),([\d.]+)", sys.stdin.read())}
print("VERDICT PASS" if p["t2"][0] > .53 and abs(p["t2"][0] - p["u1"][0]) < .015 else "VERDICT FAIL", "a drag from the first touch moves both")'
check "the old link is saved as it was" "$(groups $Q)" "t2+u1"
no_crash
echo "script done"
