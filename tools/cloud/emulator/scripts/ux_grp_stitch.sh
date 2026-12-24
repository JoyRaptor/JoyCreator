# UX-GRP-g (the owner's pick H1, 12-23): the stitch on a sound. Closed (as every old project opens) the sound goes with
# the film clip above it; a tap opens it and the sound keeps its own time; one Undo each.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-stitch
seed_project $P "TEST stitch" "$(pick_timeline 0)"
park $P
START="ABCD s=6200 t2=3500 t3=6500"
undo() { tap_text btn_undo >/dev/null 2>&1; settle 3; }
free() { settle 2; project_json $P | python3 -c 'import json, sys; print(json.load(sys.stdin)["timeline"]["audioClips"][0].get("freeOfFilm", False))'; }
stitch() { timeline_box; find_film; tap $((L_C + 53)) $((FILM_Y + 96)); settle 1; }
# without_a <shot>: delete the first clip, read where everything went, and undo it
without_a() {
    timeline_box; find_film; hold "$X_A" "$FILM_Y" 700; settle 1
    tap_text "Delete what is picked" >/dev/null; settle 2; tap_text "=Delete" >/dev/null 2>&1; settle 3; shot "$1"
    GONE="$(state $P)"; undo; check "Undo" "$(state $P)" "$START"
}
shot closed; check "an old project's sound is stitched" "$(free)" "False"
without_a closed_deleted; check "closed: it goes with the clip above it" "$GONE" "BCD s=3200 t2=500 t3=3500"
park $P; stitch; shot open; check "a tap opens it" "$(free)" "True"; check "nothing moved" "$(state $P)" "$START"
undo; check "one Undo closes it" "$(free)" "False"
stitch; check "open again" "$(free)" "True"
without_a open_deleted; check "open: the sound keeps its own time" "$GONE" "BCD s=6200 t2=500 t3=3500"
park $P; shot reopened; check "it is saved" "$(free)" "True"
stitch; shot closed_again; check "a tap closes it" "$(free)" "False"
no_crash
echo "script done"
