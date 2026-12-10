# STU-4e (Note 9 12-08): on a wide screen a project with many tracks let the timeline fill the window and the
# tool row was pushed off the bottom. Seeds a project with ten title lanes, three sound lanes and a sprite, opens it
# sideways from the start and upright-then-turned, and checks the tool row is on screen each time.
# Pass: at least one tool_* button lies fully inside the screen with a real height, in every shape.
# Also saves PreviewPip's COLUMN dump (each child's height against the column) for the reviewer.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
python3 - <<'PY'
import json
p = json.load(open('/tmp/kbd-b-main.json'))
tl = p["timeline"]
tl["textOverlays"] = [{"id": "w-t%d" % i, "text": "LANE %d" % i, "colorInt": -1, "centerX": 0.5,
                       "centerY": 0.1 + i * 0.08, "sizeFraction": 0.05, "startMs": 0, "endMs": 8000, "layerId": None}
                      for i in range(10)]
tl["audioClips"] = [{"id": "w-a%d" % i, "sourceUri": "project://a.wav", "sourceDurationMs": 10000, "inPointMs": 0,
                     "outPointMs": 8000, "offsetMs": 0, "volumeLevel": 1.0, "label": "Sound %d" % i} for i in range(3)]
p["id"] = "stu4e-wide"; p["name"] = "TEST wide tracks"
json.dump(p, open('/tmp/stu4e-wide.json', 'w'))
PY
adb push /tmp/stu4e-wide.json /data/local/tmp/stu4e-wide.json >/dev/null
d=files/faditor/projects/stu4e-wide
adb shell "run-as $PKG mkdir -p $d && run-as $PKG cp /data/local/tmp/stu4e-wide.json $d/project.json && run-as $PKG cp /data/local/tmp/kb_v.mp4 $d/v.mp4 && run-as $PKG cp /data/local/tmp/kb_a.wav $d/a.wav && run-as $PKG cp /data/local/tmp/kb_pic.png $d/pic.png"

check_tools() {
    dump
    python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
tag = sys.argv[2]
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("FAIL %s: no screen dump" % tag); sys.exit(0)
top = root.find("node")
W, H = map(int, re.findall(r"[0-9]+", top.get("bounds")))[2:4]
seen, inside = 0, 0
for n in root.iter("node"):
    rid = n.get("resource-id", "")
    if rid.split("/")[-1] in ("editor_timeline_view", "faditor_tools_overlay", "controls_section"):
        print("%s %s %s" % (tag, rid.split("/")[-1], n.get("bounds")))
    if "id/tool_" not in rid:
        continue
    x0, y0, x1, y1 = map(int, re.findall(r"[0-9]+", n.get("bounds")))
    seen += 1
    if y1 - y0 >= 24 and y0 >= 0 and y1 <= H and x1 > x0:
        inside += 1
print(("PASS" if inside > 0 else "FAIL") + " %s: %d of %d tool buttons on the %dx%d screen" % (tag, inside, seen, W, H))
PY
    adb logcat -d -s PreviewPip:I > "$OUT/pip_$1.txt"
}

# 1. sideways from the start
rot 1
open_project stu4e-wide
settle 4
see side_open
check_tools side_open

# 2. upright first, then turned
rot 0
open_project stu4e-wide
settle 4
check_tools up_open
see up_open
turned; settle 5
see up_turned
check_tools up_turned
rot 0
finish_script
echo "script done"
