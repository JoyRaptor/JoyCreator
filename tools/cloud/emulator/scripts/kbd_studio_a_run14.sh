# Export's time boxes sideways (4, 5): the card's own middle has to be slid, not the screen's lower edge.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
swipe_up_sheet() { swipe 1100 560 1100 330 900; settle 2; }
seek() { local i; for i in 1 2 3 4 5 6 7 8; do has "$1" && return 0; swipe_up_sheet; done; return 1; }
run_rows "1" 04 05
cat "$OUT/real.txt"
