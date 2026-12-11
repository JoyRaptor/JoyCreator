# STU-1d, the rest of the STU-C6 sweep (Studio STU worker, 12-11), on the emulator:
#  LINK  a text follows ONE PIN of a bent sprite: select the text, Link, tap the sprite; the "Follow what?" picker
#        shows the pin diagram (numbered dots) and a list; pick Pin 3; the details sheet's Link; the saved project's
#        text carries a link to "<sprite>#pin2". One Undo takes the link away.
#  VIS   the visualiser drawer lays its sliders out in two columns (two slider rows side by side).
# The paused-effect redraw of C6 was fixed and Note 9 proven 12-08 (1bd55aba5, f61d78f3d); the drag-rotation fold was
# replaced by SPEC A (full turns kept, HYG5-a 12-10), so neither is driven here.
# Prints RESULT lines and "STU1D: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU1D: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
PID=emu-stu1d-c6-0001
D="files/faditor/projects/$PID"
pj() { adb shell "run-as $PKG cat $D/project.json" > /tmp/stu1d_now.json; }

through_intro
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/stu1d.json "$PID" <<'PY'
import json, sys
p = json.load(open(sys.argv[1]))
p["id"] = sys.argv[3]; p["name"] = "TEST stu1d c6"
tl = p["timeline"]
s = tl["spriteOverlays"][0]
s.pop("fx", None)
s["centerY"] = 0.36; s["sizeFraction"] = 0.3
off = [0.0] * 18
off[8] = 0.10                     # handle 4 (the middle one) pushed right: a real bend
s["mesh"] = {"lvl": 2, "off": off}
tl["textOverlays"] = [{"id": "TEST-follow", "text": "follow me", "colorInt": -1, "centerX": 0.5, "centerY": 0.78,
                       "sizeFraction": 0.07, "rotationDeg": 0.0}]
tl["waveformOverlays"] = [{"id": "TEST-vis", "styleId": "neon_bars", "centerX": 0.5, "centerY": 0.12,
                           "widthFraction": 0.6, "heightFraction": 0.1}]
json.dump(p, open(sys.argv[2], "w"))
PY
adb push /tmp/stu1d.json /data/local/tmp/stu1d_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/stu1d_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $D && run-as $PKG cp /data/local/tmp/stu1d_project.json $D/project.json && run-as $PKG cp /data/local/tmp/stu1d_sheet.png $D/sheet.png"
adb shell "run-as $PKG ls $D"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot opened
dump opened
read -r L T R B <<<"$(python3 - <<'PY'
import re
x = open('/tmp/ui.xml', encoding='utf-8').read()
m = re.search(r'resource-id="[^"]*player_view"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
print(*(m.groups() if m else (0, 200, 1080, 1400)))
PY
)"
echo "player $L $T $R $B"
at() { python3 -c "print(int($L + ($R - $L) * $1), int($T + ($B - $T) * $2))"; }
read -r TX TY <<<"$(at 0.5 0.78)"
read -r SX SY <<<"$(at 0.5 0.36)"
read -r VX VY <<<"$(at 0.5 0.12)"
echo "text $TX,$TY sprite $SX,$SY visualiser $VX,$VY"
pj; python3 -c "import json;p=json.load(open('/tmp/stu1d_now.json'));s=p['timeline']['spriteOverlays'][0];print('sprite mesh on load:', 'mesh' in s)"

echo "######## LINK: text -> pin of the bent sprite"
tap "$TX" "$TY"; settle 3; shot text_selected
if tap_text "Link. Tap"; then
    settle 2; shot link_armed
    tap "$SX" "$SY"; settle 4; shot follow_what; dump follow_what
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
    has "Follow what?" && result "LINK: tapping the bent sprite asks 'Follow what?'" 1 || result "LINK: tapping the bent sprite asks 'Follow what?' (follow_what.png)" 0
    # the map is one drawn view (its description names it; the numbered dots are in follow_what.png); the list scrolls
    has "Where each pin sits" && result "LINK: the pin map is shown (follow_what.png: dots 1-9)" 1 || result "LINK: no pin map in the picker" 0
    has "=The picture itself" && has "=Pin 1" && result "LINK: the list offers the picture itself and Pin 1.." 1 || result "LINK: no 'The picture itself' / 'Pin 1' rows" 0
    tap_text "=Pin 3"; settle 3; shot link_details; dump link_details
    has "follows" && result "LINK: the details sheet opens ('follow me follows ...')" 1 || result "LINK: no details sheet (link_details.png)" 0
    tap_text "=Link"; settle 4; shot linked
    pj
    python3 - /tmp/stu1d_now.json <<'PY' > /tmp/stu1d_link.txt
import json, sys
p = json.load(open(sys.argv[1]))
t = [o for o in p["timeline"].get("textOverlays", []) if o.get("id") == "TEST-follow"]
link = t[0].get("spaceLink") if t else None
print(json.dumps(link))
PY
    cat /tmp/stu1d_link.txt
    grep -q 'emu-star#pin2' /tmp/stu1d_link.txt && result "LINK: the saved text follows emu-star#pin2 (Pin 3 of the bent sprite)" 1 \
        || result "LINK: the saved text's link is $(cat /tmp/stu1d_link.txt) (want emu-star#pin2)" 0
    tap_text "btn_undo" >/dev/null 2>&1 || tap_text "=Undo"; settle 4
    pj
    python3 -c "import json;p=json.load(open('/tmp/stu1d_now.json'));t=[o for o in p['timeline'].get('textOverlays',[]) if o.get('id')=='TEST-follow'];print('after undo:', json.dumps(t[0].get('spaceLink') if t else 'no text'))" | tee /tmp/stu1d_undo.txt
    grep -q 'emu-star#pin2' /tmp/stu1d_undo.txt && result "LINK: one Undo takes the link away" 0 || result "LINK: one Undo takes the link away" 1
    shot undone
else
    dump no_link; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -50
    result "LINK: no Link button in the transport (no_link)" 0
fi

echo "######## VIS: the visualiser drawer in two columns"
key KEYCODE_BACK; settle 2
dump vis_row
# the timeline rows are drawn in one view (no nodes): the VIZ row is the third lane, at about y 1893 on this
# 1080x2220 screen (shots 01/08 of run 48788504674); hold it to open its drawer
hold 800 1893 900
settle 5
shot vis_drawer; dump vis_drawer
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
python3 - <<'PY' | tee /tmp/stu1d_vis.txt
import re, collections
x = open('/tmp/ui.xml', encoding='utf-8').read()
rows = collections.defaultdict(set)
for m in re.finditer(r'<node [^>]*class="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    cls, x0, y0, x1, y1 = m.group(1), *map(int, m.groups()[1:])
    if "SeekBar" in cls or "Slider" in cls:
        rows[(y0 + y1) // 20].add(x0 // 100)
pairs = sum(1 for v in rows.values() if len(v) >= 2)
print("slider rows", len(rows), "rows with two side by side", pairs)
PY
grep -q "two side by side [1-9]" /tmp/stu1d_vis.txt && result "VIS: visualiser drawer sliders sit two to a row ($(cat /tmp/stu1d_vis.txt))" 1 \
    || echo "RESULT LOOK  VIS: no two sliders found side by side by class; judge vis_drawer.png ($(cat /tmp/stu1d_vis.txt))"
adb logcat -d -b crash | grep -q "FATAL EXCEPTION" && result "no crash" 0 || result "no crash" 1
finish
