# UX-GRP: the five buttons under a picked set, each tapped on its ICON, not on its name. A phone (Note 9, queue 1366)
# showed the icon swallowing the tap: only the word under it worked.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-icons
seed_project $P "TEST icons" "$(pick_timeline 0)"
park $P
# icon <label>: the middle of the icon: the button's box is the biggest thing with that hover label. Its
# bottom is cut off in the dump (2125 of 2220), so its reported middle is a strip above the icon, where a tap always
# worked: count from its top, 20 dp down
icon() {
    dump >/dev/null
    python3 - "$1" "$(adb shell wm density | grep -oE '[0-9]+' | tail -1)" "$HERE_LIB" > /tmp/icon.xy <<'PY'
import sys
sys.path.insert(0, sys.argv[3])
import uia
n = [n for n in uia.nodes("/tmp/ui.xml") if n["desc"].startswith(sys.argv[1])]
for k in n: print("  has", k["b"], k["text"], k["click"], file=sys.stderr)
n = [k for k in n if k["b"][2] > k["b"][0] and k["b"][3] > k["b"][1]]
if n:
    k = max(n, key=lambda k: (k["b"][2] - k["b"][0]) * (k["b"][3] - k["b"][1]))
    print(k["cx"], int(k["b"][1] + 20 * int(sys.argv[2]) / 160))
PY
    IX=""; IY=""; read -r IX IY < /tmp/icon.xy || true
    [ -n "$IX" ] || { fail "no button called $1 on the screen"; return; }
    echo "icon $1 at $IX,$IY"; tap "$IX" "$IY"; settle 2
}
# asked up to three times: while Joybot flies in, the screen cannot be read and the dump is the old one
yes_no() { local i; for i in 1 2 3; do if has "$1"; then echo yes; return; fi; sleep 2; done; echo no; }
timeline_box; find_film
hold "$X_B" $((FILM_Y - 118)) 700; settle 1; shot picked; check "a hold picks one" "$(picked)" "1 picked"
icon "Delete what is picked"; shot delete; check "the bin asks" "$(yes_no "Delete 1 picked")" yes
[ "$(yes_no "Delete 1 picked")" = no ] || { tap_text "=Cancel" >/dev/null; settle 1; }
icon "Fade, trim"; shot more; check "More opens its list" "$(yes_no "Trim selected")" yes
[ "$(yes_no "Trim selected")" = no ] || { key KEYCODE_BACK; settle 1; }
park_x=$((TL + 220)); [ "$(picked)" = "1 picked" ] || { tap $park_x $((FILM_Y - 118)); settle 1; hold "$X_B" $((FILM_Y - 118)) 700; settle 1; }
icon "Pick everything after"; shot after; N="$(picked)"; if [ "${N%% *}" -gt 1 ] 2>/dev/null; then pass "After picks what follows: $N"; else fail "After: $N"; fi
icon "Keep these together"; shot together; check "Together ties them" "$(yes_no "Kept together")" yes
icon "Done picking"; shot done; check "Done leaves picking" "$(picked)" ""
no_crash
echo "script done"
