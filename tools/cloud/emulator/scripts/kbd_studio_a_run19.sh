# Sideways: caption fit (9, 10) by sliding the drawer's tab strip, and the shadow angle (13) again with a later picture.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
fit_tab() { swipe 1930 40 1600 40 700; settle 2; shot "tabs_$1"; go "=Fit" 3; }
r09() { cap_open && fit_tab 09 && go "Words per caption" 3; }
r10() { cap_open && fit_tab 10 && { tap_text "=Max lines" 1; settle 3; }; }
inside() { local i; for i in 1 2 3 4; do has "$1" && return 0; swipe 1560 380 1560 170 900; settle 2; done; has "$1"; }
r13() { text_drawer && inside "=0°" && go "=0°" 3; }
run_rows "1" 09 10
for n in a b; do
    ROT=1; fresh 1
    if r13; then
        typing row13${n}_side; settle 10; shot row13${n}_side_late; note "row13${n}_late $(kbd_state)"
    else
        note "row13${n}_side: ROUTE STOPPED"
    fi
done
cat "$OUT/real.txt"
