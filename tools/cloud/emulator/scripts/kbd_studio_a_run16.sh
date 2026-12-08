# Export's time boxes sideways (4, 5): slide the card on, after the tick or the chip, until the time box is in sight.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
swipe_up_sheet() { swipe 1100 560 1100 330 900; settle 2; }
seek() { local i; for i in 1 2 3 4 5 6 7 8; do has "$1" && return 0; swipe_up_sheet; done; return 1; }
# the time boxes hold text with a colon: print the middle of the first such box that is tall enough to touch
time_box() {
    dump >/dev/null
    python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("class", "").endswith("EditText") and ":" in n.get("text", ""):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if y1 - y0 > 40 and x1 - x0 > 60:
            print((x0 + x1) // 2, (y0 + y1) // 2)
            break
PY
}
box_point() { time_box; }
slide_to_box() { local i; for i in 1 2 3 4; do [ -n "$(time_box)" ] && return 0; swipe_up_sheet; done; return 0; }
r04() { export_open && seek "Export single frame" && go "Export single frame" 2 && slide_to_box; }
r05() { export_open && seek "=Custom" && go "=Custom" 2 && slide_to_box; }
run_rows "1" 04 05
cat "$OUT/real.txt"
