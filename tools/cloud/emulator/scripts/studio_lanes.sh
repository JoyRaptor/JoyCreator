# Studio sweep leftovers: the sprite drawer's Lanes tab (do its pills fit?), the drawer title (rename), and
# the Add image sheet (Generate / Paste / Files).
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
P=files/faditor/projects/emu-sprite-fx-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
launch_app; settle 10
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "Sprite fx tab" >/dev/null 2>&1 || { tap_text "Carry on" >/dev/null 2>&1; }
settle 12
shot editor
dump editor
read -r a b c d <<<"$(grep -o 'resource-id="[^"]*player_view"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' /tmp/ui.xml | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')"
CX=$(( (${a:-0} + ${c:-1080}) / 2 )); CY=$(( (${b:-200} + ${d:-1200}) / 2 ))
echo "star at $CX,$CY"
tap "$CX" "$CY"; sleep 0.15; tap "$CX" "$CY"
settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
tap "$CX" "$CY"; sleep 0.15; tap "$CX" "$CY"
settle 4
shot drawer
tap_text "=Lanes" >/dev/null 2>&1 || tap_text "Lanes" >/dev/null 2>&1
settle 4
shot lanes_tab
dump lanes_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
key 4; settle 3
# the Add button is at the far left of the tool row: scroll back to it
swipe 150 2140 1000 2140 250; settle 1; swipe 150 2140 1000 2140 250; settle 2
shot drawer_closed
tap_text "=Add" >/dev/null 2>&1; settle 3
shot add_sheet
tap_text "Add image" >/dev/null 2>&1; settle 3
shot add_image_sheet
dump add_image_sheet
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
echo "script done"
