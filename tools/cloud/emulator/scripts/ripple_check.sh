# STU-5 ripple check: a two-clip project with a title over the second clip. Delete the first clip (the editor opens
# with it selected): the title moves with its clip and one line says so, offering "Leave them". Tap it: the title goes
# back to its clock time. One Undo then takes the whole change back.
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/ripple_project.json <<'PY'
import json, sys, copy
d = json.load(open(sys.argv[1]))
d["id"] = "emu-ripple-0001"
d["name"] = "Ripple check"
tl = d["timeline"]
tl["rippleMode"] = "ripple"
c2 = copy.deepcopy(tl["clips"][0])
c2["id"] = "emu-clip-2"
tl["clips"].append(c2)
item = copy.deepcopy(tl["layers"]["masterTrack"]["items"][0])
item["id"] = item["payloadId"] = "emu-clip-2"
item["timelineStartMs"] = 6000
tl["layers"]["masterTrack"]["items"].append(item)
tl["spriteOverlays"] = []
tl["textOverlays"] = [{"id": "emu-text-late", "text": "LATE TITLE", "colorInt": -1, "centerX": 0.5, "centerY": 0.3,
                       "sizeFraction": 0.12, "startMs": 8000, "endMs": 10000}]
json.dump(d, open(sys.argv[2], "w"))
PY
adb push /tmp/ripple_project.json /data/local/tmp/ripple_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/ripple_sheet.png >/dev/null
P=files/faditor/projects/emu-ripple-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/ripple_project.json $P/project.json && run-as $PKG cp /data/local/tmp/ripple_sheet.png $P/sheet.png"
launch_app; settle 10
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "Ripple check" >/dev/null 2>&1 || { tap_text "Carry on" >/dev/null 2>&1; }
settle 12
shot ripple_before
dump ripple_before
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
tap_text "=Delete" || tap_text "Delete" || { echo "no Delete tool in sight"; }
settle 0.5
dump ripple_line
shot ripple_line
if grep -q 'Moved 1 layer' /tmp/ui.xml; then echo "RIPPLE LINE: shown"; else echo "RIPPLE LINE: not found"; fi
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "moved\|leave\|layer" | head
tap_text "Leave them" && echo "tapped Leave them"
settle 2
dump ripple_left
shot ripple_left
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "left\|layer\|undo" | head
tap_text "=Undo" || tap_text "Undo"
settle 3
dump ripple_undone
shot ripple_undone
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "undid\|undo" | head
adb logcat -d -s RippleAnswer:I | tail -20
