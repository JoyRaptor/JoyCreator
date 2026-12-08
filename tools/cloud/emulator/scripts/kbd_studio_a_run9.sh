# Export sideways (3, 4, 5), picker and length sideways (36, 18).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "1" 05 36 18 03 04
cat "$OUT/real.txt"
