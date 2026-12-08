# Sideways with the drawer's own "beside the picture" button on: sound move readout (20) and the transcript rows.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
beside() { go "Drawer beside the picture" 3; }
r20() {
    tl_double sound; got_it; beside; shot r20_beside; list_ui r20_beside
    tap_drawer_tab Move || { swipe 1930 40 1600 40 700; settle 2; shot r20_slid; tap_drawer_tab Move; } || return 1
    go "Type a time" 3
}
run_rows "1" 20
# the same setting stays for the transcript panel: see how wide it is now
ROT=1; fresh 1; tool tool_transcript; settle 3; shot tx_beside; list_ui tx_beside
r16() { version_menu && go "Import timestamped" 3; }
r34() { version_menu && go "Rename" 3; }
run_rows "1" 16 34 15
cat "$OUT/real.txt"
