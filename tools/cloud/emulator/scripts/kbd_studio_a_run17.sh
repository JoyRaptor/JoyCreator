# Sideways, with the drawer's bottom handle dragged down: shadow angle (13), caption fit (9, 10), effect look (23).
# Then the transcript box dragged by its corner arrow, to see whether it can be made wide enough (14-16, 34).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
pull_down() { swipe 1700 445 1700 1000 900; settle 3; }
r13() { text_drawer && { pull_down; shot r13_pulled; go "=0°" 3; }; }
r09() { cap_open && { pull_down; shot r09_pulled; go "=Fit" 3; } && go "Words per caption" 3; }
r10() { cap_open && { pull_down; go "=Fit" 3; } && { tap_text "=Max lines" 1; settle 3; }; }
r23() { tool tool_adjustment && { pull_down; shot r23_pulled; go "Save look" 3; }; }
run_rows "1" 13 09 10 23
ROT=1; fresh 1; tool tool_transcript; settle 3
swipe 2170 162 1400 800 1200; settle 3; shot tx_dragged; list_ui tx_dragged
cat "$OUT/real.txt"
