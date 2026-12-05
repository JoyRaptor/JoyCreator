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
# The line stays 5 s and each adb step here costs about a second: work out the pill's place first, tap it first,
# photograph after (an earlier run's shot of the line itself: tasks/screens/stu5-ripple-line-20261205/).
read -r W H <<<"$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')"
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
dp() { echo $(( $1 * DEN / 160 )); }
PX=$(( W - $(dp 58) )); PY=$(( H - $(dp 60) ))   # no navigation bar on this emulator; the banner sits 24 dp up
echo "pill guess at $PX,$PY (screen ${W}x${H}, density $DEN)"
tap_text "=Delete" || tap_text "Delete" || { echo "no Delete tool in sight"; }
settle 1.5
tap "$PX" "$PY"
settle 0.5
shot ripple_left
settle 3
shot ripple_left_settled
adb logcat -d -s RippleAnswer:I | tail -20
tap_text "=Undo" || tap_text "Undo"
settle 3
shot ripple_undone
adb logcat -d -s RippleAnswer:I | tail -5
