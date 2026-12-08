# Sideways, sliding inside the short drawer itself: shadow angle (13), caption fit (9, 10), effect look (23).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
# slide the drawer's own body up, up to four times, until the thing is listed
inside() { local i; for i in 1 2 3 4; do has "$1" && return 0; swipe 1560 380 1560 170 900; settle 2; shot "inside_${2}_$i"; done; has "$1"; }
r13() { text_drawer && inside "=0°" 13 && go "=0°" 3; }
r09() { cap_open && inside "=Fit" 09 && go "=Fit" 3 && inside "Words per caption" 09b && go "Words per caption" 3; }
r10() { cap_open && inside "=Fit" 10 && go "=Fit" 3 && inside "=Max lines" 10b && { tap_text "=Max lines" 1; settle 3; }; }
r23() { tool tool_adjustment && inside "Save look" 23 && go "Save look" 3; }
run_rows "1" 09 10 13 23
cat "$OUT/real.txt"
