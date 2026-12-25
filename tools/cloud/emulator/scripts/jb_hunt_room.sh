# Paint hunt (12-25): graphics memory runs short while a drawing opens and while a frame is duplicated, and another drawing
# opens under the pen (PaintHuntBench "open", "frame", "switch"). One brush of each kind.
# limit: 2400
. "$HERE_LIB/lib_hunt.sh"
l2_big_heap
hunt room "media:paste:Oil round,media:paste:Palette knife 1,media:dry:2B,media:wet:Wash" --es jb_hunt_cases open,frame,switch
