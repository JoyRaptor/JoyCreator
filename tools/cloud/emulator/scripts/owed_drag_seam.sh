# W1-P022: the purple landing line while an object's edge is trimmed and while an object is moved.
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
ends() { project_json "$1" | python3 -c 'import json,sys; t=json.load(sys.stdin)["timeline"]; print([(o["id"][-2:], o.get("startMs"), o.get("endMs")) for o in t.get("textOverlays",[])])'; }
seed_project TEST-p022 "TEST p022" "$three_titles"
open_studio TEST-p022
shot p022_open
tap 760 1893; settle 5; shot p022_selected
echo "before: $(ends TEST-p022)"
# trim THREE's right edge slowly and look while the finger is still down
adb shell input swipe 1032 1893 800 1893 12000 >/dev/null 2>&1 &
drag=$!; sleep 7; shot p022_trimming; wait $drag; settle 6; shot p022_trimmed
echo "after trim: $(ends TEST-p022)"
# move it: hold, then carry it along the row
adb shell input draganddrop 660 1893 860 1893 12000 >/dev/null 2>&1 &
drag=$!; sleep 8; shot p022_moving; wait $drag; settle 6; shot p022_moved
echo "after move: $(ends TEST-p022)"
