# Studio edge hunt: seven different kinds of edit, then Undo one at a time and Redo one at a time. After every press the
# whole saved timeline must be exactly what it was at that point.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-mix
seed_project $P "TEST mix" "$(pick_timeline 0)"
rm -rf /tmp/mix; mkdir -p /tmp/mix
snap() { settle 3; project_json $P > "/tmp/mix/$1.json"; }
cat > /tmp/same.py <<'PY'
import json, sys
def flat(v, p=""):
    if isinstance(v, dict):
        for k in v: yield from flat(v[k], p + "." + k)
    elif isinstance(v, list):
        yield p + "#", len(v)
        for i, x in enumerate(v): yield from flat(x, "%s[%d]" % (p, i))
    else: yield p, v
a, b = [dict(flat(json.load(open("/tmp/mix/%s.json" % f))["timeline"])) for f in sys.argv[2:4]]
d = ["%s: %s -> %s" % (k, a.get(k, "none"), b.get(k, "none")) for k in sorted(set(a) | set(b)) if a.get(k) != b.get(k)]
if sys.argv[1] == "?": sys.exit(0 if d else 1)
print("VERDICT", "FAIL" if d else "PASS", sys.argv[1], "%d differences" % len(d) if d else "")
for x in d[:25]: print("   ", x[:200])
PY
same() { python3 /tmp/same.py "$1" "$2" "$3"; }
N=0; NAMES=()
did() {   # <name>: the edit just made becomes a step, if it changed anything
    local n=$((N + 1)); snap "$n"; shot "did_$1"
    if python3 /tmp/same.py "?" "$N" "$n"; then N=$n; NAMES[$N]=$1; echo "step $N: $1"; else echo "NOTE $1 changed nothing"; fi
}
# opened and left once, so the file is as the app itself writes it before the first edit
park $P; key 3; settle 2; park $P; snap 0
tool_tap tool_split; settle 3; did split
timeline_box; find_film; tap $((R_B - 40)) "$FILM_Y"; settle 2; find_film; adb shell input swipe $((R_B + 8)) "$FILM_Y" $((R_B - 100)) "$FILM_Y" 1500; settle 2; did trim
tool_tap tool_duplicate; settle 3; did duplicate
tool_tap tool_flip; settle 3; tap_text "=Flip Horizontal" >/dev/null; settle 2; did flip
timeline_box; read -r a b c d <<< "$(bounds "Drag to slide everything")"
if [ -n "${c:-}" ]; then x=$(((a + c) / 2)); y=$(((b + d) / 2)); else x=640; y=$((TT + 57)); fi
adb shell input swipe $x $y $((x + 160)) $y 1500; settle 2; did push
find_film; tap_text btn_select_mode >/dev/null; settle 2
swipe $((TR - 12)) $((TB - 12)) $((TL + 12)) $((FILM_Y - 60)) 1500; settle 2; echo "$(picked)"
adb shell input swipe "$X_B" "$FILM_Y" $((X_B + 170)) "$FILM_Y" 1800; settle 2; did move_set
tap_text "Done picking" >/dev/null; settle 2
tool_tap tool_delete; settle 3; tap_text "=Delete" >/dev/null 2>&1; settle 2; did delete
echo "$N edits: ${NAMES[*]}"
for ((i = N; i >= 1; i--)); do tap_text btn_undo >/dev/null; snap "u$i"; same "Undo ${NAMES[$i]}" $((i - 1)) "u$i"; done; shot all_undone
for ((i = 1; i <= N; i++)); do tap_text btn_redo >/dev/null; snap "r$i"; same "Redo ${NAMES[$i]}" "$i" "r$i"; done; shot all_redone
open_studio $P; snap reopened; same "closed and opened again" "$N" reopened
tap_text btn_undo >/dev/null; snap last; same "Undo after opening again" $((N - 1)) last
cp /tmp/mix/*.json "$OUT/" 2>/dev/null
no_crash
echo "script done"
