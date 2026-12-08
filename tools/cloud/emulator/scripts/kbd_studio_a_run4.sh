# Captions drawer boxes (7 to 12), upright.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 11 12 09 10 07 08
cat "$OUT/real.txt"
