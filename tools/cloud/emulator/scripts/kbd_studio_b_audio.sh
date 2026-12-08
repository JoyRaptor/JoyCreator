# Rows 25-27 (audio drawer: level, pan, fade seconds). Upright, then turned with the drawer open.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_audio() {
    open_project kbd-b-main
    hold 700 1975; settle 4
    tap_text "Got it" >/dev/null 2>&1; settle 2
}
one() {  # <row tag> <value needle> <side: up|side>
    open_audio
    [ "$3" = side ] && turned
    tap_text "$2" || { see "$1_$3_novalue"; rot 0; return 1; }
    settle 4; see "$1_$3_popup"
    typing "$1_$3"
    close_kbd
    [ "$3" = side ] && rot 0
}
one row025 "=100%" up
one row026 "=C" up
one row027 "=0ms" up
one row025 "=100%" side
one row026 "=C" side
one row027 "=0ms" side
finish_script
