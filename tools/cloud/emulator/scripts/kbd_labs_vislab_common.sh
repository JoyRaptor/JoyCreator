# VisLab rows 89-93. SIDE = up | side. The look is held still (vislab_still) so the screen can be read.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro; settle 3
[ "$SIDE" = side ] && rot 1
open_vis() {   # open_vis <built-in look id>
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --es vislab_look "$1" --ez vislab_still true >/dev/null
    settle 15
    # the launcher in between turns the screen upright again: turn it once the room is in front
    [ "$SIDE" = side ] && { rot 0; rot 1; }
    go "Open the editor" 6
}
reach() {
    if [ "$SIDE" = side ]; then find_down "$1" 1800 900 450 "${2:-20}"; else find_down "$1" 540 1950 1400 "${2:-20}"; fi
}
# pick_layer <word>: tap the layer row ("Edit <name>") whose name holds the word
pick_layer() {
    reach "Edit $1" 4 && go "Edit $1" 3
}
PART=${PART:-0}
if [ "$PART" != 2 ]; then
open_vis smoke-words
shot editor; list_ui editor 90
# row 89: the words layer's "Your words"
go "Edit Smoke" 3
reach "=Your words" 8 && go "=Your words" 4 && judge 89 "$SIDE" && leave

[ "$PART" = 3 ] || {
open_vis smoke-words
reach "Save as a part" 8 && go "Save as a part" 4 && judge 90 "$SIDE" && leave
}

fi
if [ "$PART" != 1 ]; then
[ "$PART" = 3 ] || {
open_vis smoke-words
reach "=Duplicate" && go "=Duplicate" 4 && judge 91 "$SIDE" && leave

open_vis smoke-words
reach "=Rename" && go "=Rename" 4 && judge 92 "$SIDE" && leave
}

open_vis trap-halo
shot editor_trap; list_ui editor_trap 90
# row 93: the picture layer's "Words in a look", a TextLab look, then the words (the picture is the fifth layer)
if ! has "Words in a look"; then
    dump
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
rows = [n for n in ET.parse(sys.argv[1]).getroot().iter("node") if n.get("content-desc", "").startswith("Edit ")]
rows = [n for n in rows if n.get("content-desc") != "Edit"]
if rows:
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", rows[-1].get("bounds")))
    print(x0 + (x1 - x0) // 3, (y0 + y1) // 2)
PY
)
    [ -n "$xy" ] && { adb shell input tap $xy; settle 3; }
    shot trap_layer; list_ui trap_layer 90
fi
reach "Words in a look" && go "Words in a look" 6 && {
    shot textlook_list; list_ui textlook_list 30
    go "·" 6 && judge 93 "$SIDE" && leave
}
fi
finish
