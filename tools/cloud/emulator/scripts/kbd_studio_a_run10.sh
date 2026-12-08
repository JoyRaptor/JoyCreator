# Title drawer name (24), effect look sideways (23), filter preset sideways again (22).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0 1" 24
run_rows "1" 23
cat "$OUT/real.txt"
