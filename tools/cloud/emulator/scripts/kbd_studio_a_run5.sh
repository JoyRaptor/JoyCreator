# Transcript panel boxes (6, 14, 15, 16, 34) and the Move tab (20), upright.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 15 14 16 34 06 20
cat "$OUT/real.txt"
