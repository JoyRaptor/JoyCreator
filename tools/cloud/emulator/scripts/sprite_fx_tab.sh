# Sprite effects (owner 11-28): a project with one star sprite carrying an Invert effect, opened in Studio; the sprite's
# drawer opened (double-tap on it) on its Effects tab. Shots: the preview (the star drawn inverted) and the Effects tab.
# The project is pushed straight into the debug app's own storage (run-as), so no import steps are needed.
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
P=files/faditor/projects/emu-sprite-fx-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
adb shell run-as "$PKG" ls "$P"
launch_app; settle 10
tap_text "Got it" >/dev/null 2>&1; settle 2
shot lobby
tap_text "Sprite fx tab" >/dev/null 2>&1 || { tap_text "Carry on" >/dev/null 2>&1; }
settle 12
shot editor
dump editor
# The preview: the player view's box from the dump; the star sits at its centre.
read -r CX CY <<<"$(python3 - <<'PY'
import re
x = open('/tmp/ui.xml', encoding='utf-8').read()
m = re.search(r'resource-id="[^"]*player_view"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
if m:
    a, b, c, d = map(int, m.groups())
    print((a + c) // 2, (b + d) // 2)
else:
    print(540, 700)
PY
)"
echo "star at $CX,$CY"
tap "$CX" "$CY"; sleep 0.15; tap "$CX" "$CY"
settle 4
shot drawer
tap_text "=Effects" >/dev/null 2>&1 || tap_text "Effects" >/dev/null 2>&1
settle 4
shot effects_tab
dump effects_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
echo "script done"
