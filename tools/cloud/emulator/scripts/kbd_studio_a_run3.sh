# Export (3, 4, 5), colour picker numbers (36), solid length (18), title drawer name (24).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 03 04 05 36 18 24
run_rows "1" 03 04 05 36 18 24
cat "$OUT/real.txt"
