# Rows 1, 17, 21, 22, 23, 2: title, time readout, canvas custom, filter preset, effect look, custom crop.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0 1" 01 17 21 22 23 02
cat "$OUT/real.txt"
