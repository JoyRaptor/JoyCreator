# UX-GRP: the five buttons under a picked set, each tapped on its ICON, not on its name. A phone (Note 9, queue 1366)
# showed the icon swallowing the tap: only the word under it worked.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-icons
seed_project $P "TEST icons" "$(pick_timeline 0)"
park $P
# icon <name>: the middle of the icon, from the button's own name in the pick bar (the lowest and last such word)
icon() {
    dump >/dev/null
    python3 - "$1" "$(adb shell wm density | grep -oE '[0-9]+' | tail -1)" "$HERE_LIB" > /tmp/icon.xy <<'PY'
import sys
sys.path.insert(0, sys.argv[3])
import uia
n = [n for n in uia.nodes("/tmp/ui.xml") if n["text"] == sys.argv[1]]
if n: print(n[-1]["cx"], int(n[-1]["b"][1] - 14 * int(sys.argv[2]) / 160))
PY
    read -r IX IY < /tmp/icon.xy || true
    echo "icon $1 at ${IX:-none},${IY:-none}"; tap "$IX" "$IY"; settle 2
}
yes_no() { if has "$1"; then echo yes; else echo no; fi; }
timeline_box; find_film
hold "$X_B" $((FILM_Y - 118)) 700; settle 1; shot picked; check "a hold picks one" "$(picked)" "1 picked"
icon Delete; shot delete; check "the bin asks" "$(yes_no "Delete 1 picked")" yes
[ "$(yes_no "Delete 1 picked")" = no ] || { tap_text "=Cancel" >/dev/null; settle 1; }
icon More; shot more; check "More opens its list" "$(yes_no "Trim selected")" yes
[ "$(yes_no "Trim selected")" = no ] || { key KEYCODE_BACK; settle 1; }
park_x=$((TL + 220)); [ "$(picked)" = "1 picked" ] || { tap $park_x $((FILM_Y - 118)); settle 1; hold "$X_B" $((FILM_Y - 118)) 700; settle 1; }
icon After; shot after; N="$(picked)"; if [ "${N%% *}" -gt 1 ] 2>/dev/null; then pass "After picks what follows: $N"; else fail "After: $N"; fi
icon Together; shot together; check "Together ties them" "$(yes_no "Kept together")" yes
icon Done; shot done; check "Done leaves picking" "$(picked)" ""
no_crash
echo "script done"
