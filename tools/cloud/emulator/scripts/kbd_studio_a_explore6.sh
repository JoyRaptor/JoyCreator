# The title drawer scrolled to its shadow row (13), once the coach mark is gone; then the object menu (19).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
fresh 0; tl_hold text; settle 3; got_it; look text_open
swipe 540 390 540 120 800; settle 2; look text_scroll1
swipe 540 447 540 1200 900; settle 2; look text_pulled
xf_seed
run_rows "0" 19
cat "$OUT/real.txt"
