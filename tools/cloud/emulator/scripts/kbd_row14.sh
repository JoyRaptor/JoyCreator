# Row 14 (rename paragraph from a collapsed label), upright. Fails on builds before the collapsed-label fix.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 14
cat "$OUT/real.txt"
