# STU-8g + DLG-f: a refused lane move, seen. Two stars play over the whole film in the sprite project, one lane each; star B's Lanes tab must show "Up a lane" faint (that lane holds star A at the same time), and a
# press must refuse with "That lane is occupied at this time" (JoyToast, Joybot beside it: DLG-f's look, his body must not
# cover the first word). "Down a lane" is the control. Results: $OUT/result.txt; pictures show the chips and the toast.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

A="$HERE_LIB/assets/sprite_fx"
P=files/faditor/projects/emu-sprite-fx-0001
python3 - "$A/project.json" /tmp/two_stars.json <<'PY'
import json, sys, copy
p = json.load(open(sys.argv[1], encoding="utf-8"))
a = p["timeline"]["spriteOverlays"][0]
a["centerX"] = 0.28; a["sizeFraction"] = 0.25; a["name"] = "Star A"
b = copy.deepcopy(a); b["id"] = "emu-star-b"; b["centerX"] = 0.72; b["name"] = "Star B"
p["timeline"]["spriteOverlays"].append(b)
json.dump(p, open(sys.argv[2], "w", encoding="utf-8"))
PY
adb shell am force-stop "$PKG"; settle 2
adb push /tmp/two_stars.json /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
# straight into the Studio by id: a tap on the lobby card sometimes only lands on the lobby
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id emu-sprite-fx-0001 >/dev/null
settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
vt; [ -n "$(vbox player_container)" ] || { shot not_in_studio; res "FAIL setup: the Studio did not open the sprite project"; exit 0; }
shot editor

# hold on a point of the picture at fraction fx of its width (the stars sit at 0.28 and 0.72), then the Lanes tab
open_lanes_at() {
    local fx=$1
    vt; local b; b=$(vbox player_container); [ -n "$b" ] || return 1
    set -- $b
    local x=$(( $1 + ($3 - $1) * fx / 100 )) y=$(( ($2 + $4) / 2 ))
    adb shell input swipe $x $y $x $y 900; settle 5
    tap_text "Got it" >/dev/null 2>&1 && { settle 1; adb shell input swipe $x $y $x $y 900; settle 5; }
    # the selected sprite's full drawer also comes from the toolbar's Motion Blur tool (it opens the Effects tab)
    drawer_up || { tap_text "=Motion Blur" >/dev/null 2>&1; settle 5; }
    drawer_up || return 1
    tap_text "=Lanes" >/dev/null 2>&1 || tap_text "Lanes" >/dev/null 2>&1 || {
        # the Lanes tab is the last one: fling the tab strip to its end
        local d; d=$(vbox ObjectDrawer); set -- $d
        local yy=$(( $2 + 60 ))
        for k in 1 2 3; do adb shell input swipe $(( $3 - 10 )) $yy $(( $1 + 10 )) $yy 120; settle 1; done
        tap_text "=Lanes" >/dev/null 2>&1 || adb shell input tap $(( $3 - 30 )) $yy
    }
    settle 3
}
close_drawer() { key KEYCODE_BACK; settle 2; drawer_up && { key KEYCODE_BACK; settle 2; }; true; }

# The loader already gives each star its own lane (Star A on top, Star B under it, both the whole film), so star B's
# "Up a lane" points at a lane that holds star A over the same time.
open_lanes_at 72 || { shot no_drawer_b; res "FAIL setup: star B's drawer did not open"; exit 0; }
settle 2
shot b_lanes_chips
dump b_lanes; cp /tmp/ui.xml "$OUT/b_lanes.xml" 2>/dev/null
vt b_lanes
# the chips' enabled state as the screen list reports it
python3 - /tmp/ui.xml <<'PY' | tee -a "$R"
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="replace").read()
for want in ("Up a lane", "Down a lane"):
    m = re.search(r'<node[^>]*(?:text|content-desc)="[^"]*%s[^"]*"[^>]*>' % re.escape(want), x)
    if not m: print("INFO chip %s: not in the screen list" % want); continue
    en = re.search(r'enabled="(\w+)"', m.group(0)); cl = re.search(r'clickable="(\w+)"', m.group(0))
    print("INFO chip %s: enabled=%s clickable=%s" % (want, en and en.group(1), cl and cl.group(1)))
PY
adb logcat -c
tap_text "Up a lane" >/dev/null 2>&1 || res "FAIL no Up a lane chip"
sleep 0.4; shot b_up_toast_0s
sleep 0.8; shot b_up_toast_1s
dump up_toast; cp /tmp/ui.xml "$OUT/up_toast.xml" 2>/dev/null
if grep -q "occupied at this time" /tmp/ui.xml || adb logcat -d | grep -q "occupied at this time"; then
    res "PASS Up a lane refused with \"That lane is occupied at this time\""
else
    res "LOOK Up a lane refusal: b_up_toast_0s / b_up_toast_1s (toast text not in the screen list)"
fi
settle 3; shot b_after_up
tap_text "Down a lane" >/dev/null 2>&1 && { sleep 0.6; shot b_down_toast; } || res "INFO no Down a lane chip (B may sit on the bottom lane)"
settle 3; shot b_after_down
res "LOOK 8g faint chip: b_lanes_chips (Up a lane should be faint, Down a lane normal)"
res "LOOK DLG-f: b_up_toast_0s / b_up_toast_1s (Joybot beside the toast, not over its first word)"
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
