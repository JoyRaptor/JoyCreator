# The title drawer's shadow controls (row 13), and a cross-fade between two sound lanes (the way into the object menu, row 19).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
fresh 0; text_drawer; tap_drawer_effects; look text_effects
fresh 0; text_drawer; swipe 540 445 540 1200 700; settle 2; look text_more
xf_seed
fresh 0; look xfade
