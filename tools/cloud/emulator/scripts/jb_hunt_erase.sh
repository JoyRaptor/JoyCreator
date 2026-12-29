# The eraser over plain, pencil, watercolour and oil paint, with editable lines off and on (PaintHuntBench "erase", 12-24).
# limit: 2400
. "$HERE_LIB/lib_hunt.sh"
l2_big_heap
hunt erase "media:dry:HB,media:wet:Round,media:paste:Oil round" --es jb_hunt_cases erase
