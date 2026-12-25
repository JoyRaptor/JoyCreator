# Paint hunt (12-25): graphics memory runs short in the stroke's last piece, forced (PaintHuntBench "lift"): one Undo, told, and
# the next stroke paints. Every kind of brush.
# limit: 2400
. "$HERE_LIB/lib_hunt.sh"
l2_big_heap
hunt lift "media:paste:Fan blender,media:paste:Impasto flat,media:paste:Oil round,media:paste:Palette knife 1,media:dry:Proto Pencil,media:dry:2B" --es jb_hunt_cases lift
