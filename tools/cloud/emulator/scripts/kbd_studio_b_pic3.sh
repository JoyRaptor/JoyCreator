# Row 29 (mask angle) both ways, row 28 sideways, and row 37 sideways after enlarging the little picture.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_pic() {
    open_project kbd-b-main
    hold 540 680; settle 4
    tap_text "Got it" >/dev/null 2>&1; settle 2
}
# row 28 sideways first (the drawer is still on its first tab)
open_pic
turned
tap_text "Drawer beside the picture"; settle 3; see row028_side_beside
tap_text "=Transform"; settle 2
tap_text "=50%"; settle 4; see row028_side_popup
typing row028_side; close_kbd
see row028_side_after
tap_text "Drawer beside the picture" >/dev/null 2>&1; settle 2
rot 0
# row 29 upright: add a mask shape, tap the rotation number (780..859 x 550..579 in the drawer)
open_pic
tap_text "=Mask"; settle 3
tap_text "Add a mask shape"; settle 3
tap 819 564; settle 4; see row029_up_popup
typing row029_up; close_kbd
key 4; settle 2
# row 29 sideways: open the drawer upright on the Mask tab, then turn and tap the number
open_pic
tap_text "=Mask"; settle 3
turned
see row029_side_open
rotxy() {
    dump
    python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
ns = list(ET.parse(sys.argv[1]).getroot().iter("node"))
box = lambda n: list(map(int, re.findall(r"[0-9]+", n.get("bounds"))))
lab = [box(n) for n in ns if n.get("text") == "Rotation"]
if lab:
    a = lab[0]
    c = (a[1] + a[3]) // 2
    vals = [box(n) for n in ns if n.get("clickable") == "true" and re.fullmatch(r"-?[0-9]+", n.get("text", ""))
            and abs((box(n)[1] + box(n)[3]) // 2 - c) < 25]
    if vals:
        b = vals[0]
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
PY
}
xy=$(rotxy); echo "rotation value at: $xy"
if [ -z "$xy" ]; then tap_text "Drawer beside the picture"; settle 3; see row029_side_beside; xy=$(rotxy); echo "rotation value at: $xy"; fi
[ -n "$xy" ] && adb shell input tap $xy
settle 4; see row029_side_popup
typing row029_side; close_kbd
rot 0
# row 37 sideways: search opened upright, turned, then the little picture enlarged / the drawer layout changed
open_project kbd-b-main
tool tool_transcript
tap_text "transcript_search_btn"; settle 3
turned
tap 2169 160; settle 3; see row037_side_expanded
typing row037_side
finish_script
