# Studio transcript search held sideways (12-08 report from the keyboard sweep: the panel squeezed to a sliver in
# landscape, no keyboard open). Opens the transcript on a seeded project with words, sideways from the start and
# upright-then-turned, opens the search, and prints the panel's and the search box's size in dp, with a picture each.
# Pass: the panel is at least 200 dp wide and 120 dp tall, and the search box at least 80 dp wide.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
measure() {
    dump
    python3 - /tmp/ui.xml "$DEN" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
den = int(sys.argv[2]) / 160.0
tag = sys.argv[3]
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("FAIL %s: no screen dump" % tag); sys.exit(0)
sizes = {}
for n in root.iter("node"):
    rid = n.get("resource-id", "").split("/")[-1]
    if rid in ("transcript_panel", "transcript_search_input", "transcript_search_bar", "player_container"):
        x0, y0, x1, y1 = map(int, re.findall(r"[0-9]+", n.get("bounds")))
        sizes[rid] = (round((x1 - x0) / den), round((y1 - y0) / den))
        print("%s %s: %d x %d dp (px %d,%d-%d,%d)" % (tag, rid, sizes[rid][0], sizes[rid][1], x0, y0, x1, y1))
p = sizes.get("transcript_panel")
s = sizes.get("transcript_search_input")
ok = p is not None and p[0] >= 200 and p[1] >= 120 and (s is None or s[0] >= 80)
print(("PASS" if ok else "FAIL") + " %s: panel %s, search box %s" % (tag, p, s))
PY
}

# 1. sideways from the start
open_project kbd-b-main
turned
{ tool tool_transcript || tool tool_transcript; }; settle 3
see side_panel
measure side_panel
tap_text "transcript_search_btn"; settle 3
close_kbd
see side_search
measure side_search

# 2. upright first, then turned
rot 0
open_project kbd-b-main
{ tool tool_transcript || tool tool_transcript; }; settle 3
measure up_panel
tap_text "transcript_search_btn"; settle 3
close_kbd
see up_search
measure up_search
turned; settle 3
close_kbd
see turned_search
measure turned_search
finish_script
echo "script done"
