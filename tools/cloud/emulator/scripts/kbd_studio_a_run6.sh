# Caption rows still open upright: 11 (picture was taken before the keyboard drew), 12, 10, 7, 8.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 11 12 10 07 08
cat "$OUT/real.txt"
