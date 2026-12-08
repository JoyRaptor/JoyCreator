# Sideways again with the drawer's MORE opened: shadow angle (13), caption fit (9, 10), import style (12),
# and the object menu sheet pulled up (19).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
# open the rest of a sideways drawer
more_side() { adb shell input tap 1865 423; settle 4; }
r13() {
    text_drawer || return 1
    more_side; shot r13_more; list_ui r13_more
    if ! has "=0°"; then swipe 1800 600 1800 250 900; settle 3; shot r13_scrolled; list_ui r13_scrolled; fi
    go "=0°" 3
}
r09() { cap_open && { more_side; shot r09_more; list_ui r09_more; go "=Fit" 3; } && go "Words per caption" 3; }
r10() { cap_open && { more_side; go "=Fit" 3; } && { tap_text "=Max lines" 1; settle 3; }; }
r12() { cap_open && { swipe 2080 258 1650 258 900; settle 3; shot r12_slid; go "Import style from text" 3; }; }
run_rows "1" 13 09 10 12
xf_seed
ROT=1; fresh 1
adb shell input tap 1388 786; settle 3; shot xf_open
swipe 1100 1070 1100 300 700; settle 3; shot xf_pulled; list_ui xf_pulled
adb shell input tap 1300 336; settle 3; shot xf_retarget; list_ui xf_retarget
if go "Type a time to jump" 3; then typing row19_side; else note "row19_side: ROUTE STOPPED"; look row19_side_stopped; fi
cat "$OUT/real.txt"
