# Rows 22 upright and 23 sideways again (the first run flung the tool row / swiped the wrong place).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 22
run_rows "1" 23
cat "$OUT/real.txt"
