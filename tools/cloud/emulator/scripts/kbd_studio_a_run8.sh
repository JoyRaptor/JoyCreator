# Transcript rows and the Move tab, sideways.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "1" 15 16 34 06 20 14
cat "$OUT/real.txt"
