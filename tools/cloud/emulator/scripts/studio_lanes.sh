# Studio: the Add image sheet (Generate / Paste / Files), then a sprite drawer's Lanes tab (do its pills fit?).
. "$HERE_LIB/lib_app.sh"
# 1. a fresh install seeds a picture through Add > Add image > Files (shot seed_add_image is the new sheet)
seed_picture_project || echo "seed_picture_project stopped early"
# 2. the sprite project
A="$HERE_LIB/assets/sprite_fx"
adb shell am force-stop "$PKG"; settle 2
# with the system picker on, a relaunch asks for the Joy Creator folder first: switch it off again
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
P=files/faditor/projects/emu-sprite-fx-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "Sprite fx tab" >/dev/null 2>&1 || { shot lobby_no_sprite_project; }
settle 12
shot editor
# the Star bar on the timeline: one shell, so the two taps arrive close enough to count as a double-tap
double_tap() { adb shell "input tap $1 $2 & sleep 0.12; input tap $1 $2"; }
read -r tl tt tr tb <<<"$(dump; grep -o 'resource-id="[^"]*editor_timeline_view"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' /tmp/ui.xml | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')"
BX=$(( ${tr:-1064} * 3 / 4 )); BY=$(( ${tt:-1735} + 158 ))
echo "star bar at $BX,$BY"
double_tap "$BX" "$BY"; settle 4
tap_text "Got it" >/dev/null 2>&1 && { settle 1; double_tap "$BX" "$BY"; settle 4; }
shot drawer
tap_text "=Lanes" >/dev/null 2>&1 || tap_text "Lanes" >/dev/null 2>&1
settle 4
shot lanes_tab
dump lanes_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -v "tool_" | head -60
echo "script done"
