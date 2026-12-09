# STU-5 choice A, the flip (12-08): clips overlap at a transition. An OLDER project (saved before the choice: no
# clipsOverlapAtTransitions key) with two 6 s picture clips, a 1 s dissolve between them and a title at 8-10 s over
# the second clip. Opening it moves it onto the new clock once: 1 s shorter (12 s -> 11 s), the second clip starts at
# 5 s, the title moves with its footage to 7-9 s. Close & Save writes the flag. Settings shows the tick box.
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/overlap_project.json <<'PY'
import json, sys, copy
d = json.load(open(sys.argv[1]))
d["id"] = "emu-overlap-0001"
d["name"] = "Overlap switch"
tl = d["timeline"]
tl.pop("clipsOverlapAtTransitions", None)
tl["rippleMode"] = "ripple"
c2 = copy.deepcopy(tl["clips"][0])
c2["id"] = "emu-clip-2"
tl["clips"].append(c2)
item = copy.deepcopy(tl["layers"]["masterTrack"]["items"][0])
item["id"] = item["payloadId"] = "emu-clip-2"
item["timelineStartMs"] = 6000
tl["layers"]["masterTrack"]["items"].append(item)
tl["spriteOverlays"] = []
tl["transitions"] = [{"type": "CROSS_DISSOLVE", "durationMs": 1000, "clipIndex": 0}]
tl["textOverlays"] = [{"id": "emu-text-late", "text": "LATE TITLE", "colorInt": -1, "centerX": 0.5, "centerY": 0.3,
                       "sizeFraction": 0.12, "startMs": 8000, "endMs": 10000}]
if d.get("schemaVersion", 0) >= 16:
    d["schemaVersion"] = 15
json.dump(d, open(sys.argv[2], "w"))
PY
adb push /tmp/overlap_project.json /data/local/tmp/overlap_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/overlap_sheet.png >/dev/null
P=files/faditor/projects/emu-overlap-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/overlap_project.json $P/project.json && run-as $PKG cp /data/local/tmp/overlap_sheet.png $P/sheet.png"
launch_app; settle 10
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "Overlap switch" >/dev/null 2>&1 || { tap_text "Carry on" >/dev/null 2>&1; }
settle 12
shot overlap_opened
dump overlap_opened
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60

# Close & Save, then read what was written.
key 4; settle 1.5
tap_text "=Close" || tap_text "Close" || true
settle 2
shot overlap_close
tap_text "Close & Save" || tap_text "Save" || true
settle 4
adb shell "run-as $PKG cat $P/project.json" > /tmp/overlap_saved.json
python3 - /tmp/overlap_saved.json <<'PY'
import json, sys
try:
    d = json.load(open(sys.argv[1]))
except Exception as e:
    print("FAIL could not read the saved project:", e); sys.exit(0)
tl = d["timeline"]
flag = tl.get("clipsOverlapAtTransitions")
title = [t for t in tl.get("textOverlays", []) if t.get("id") == "emu-text-late"]
start = title[0].get("startMs") if title else None
end = title[0].get("endMs") if title else None
print(("PASS" if flag is True else "FAIL") + " saved clipsOverlapAtTransitions =", flag)
print(("PASS" if start == 7000 and end == 9000 else "FAIL") + " title moved with its footage: %s-%s ms (want 7000-9000)" % (start, end))
print("schemaVersion", d.get("schemaVersion"))
PY

# Reopen: the length reads 11 s, and Settings has the tick box for the older clock.
tap_text "Overlap switch" >/dev/null 2>&1; settle 12
shot overlap_reopened
dump overlap_reopened
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "00:1|00:0|/ " | head -10
# Settings is in the bottom tool row once nothing is selected (Back deselects the clip the editor opens with).
key 4; settle 2
read -r W H <<<"$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')"
for k in 1 2 3 4 5 6; do
  tap_text "tool_settings" >/dev/null && break
  swipe $(( W * 8 / 10 )) $(( H - 90 )) $(( W * 2 / 10 )) $(( H - 90 )) 300; settle 1
done
settle 3
for k in 1 2 3 4; do
  dump overlap_settings
  if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -q "Clips overlap at transitions"; then
    echo "PASS Settings shows 'Clips overlap at transitions'"; break
  fi
  [ "$k" = 4 ] && echo "FAIL no overlap tick box in Settings"
  swipe $(( W / 2 )) $(( H * 8 / 10 )) $(( W / 2 )) $(( H * 3 / 10 )) 400; settle 2
done
shot overlap_settings
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -20
echo "script done"
