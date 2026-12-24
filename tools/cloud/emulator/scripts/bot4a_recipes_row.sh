# BOT4-a: the recipes row and its "For new recordings" chip, seen. One recipe file is put where Joybot keeps recipes when
# no Joy Creator folder is chosen (the app's own joybot/recipes/), the sprite_fx project is opened in the Studio, and Joybot's
# chat must show the "My recipes" chip; tapping it shows the recipe as a row with "For new recordings"; tapping that turns
# it on (solid cyan) and writes "offerForNewRecordings": true into the file. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

A="$HERE_LIB/assets/sprite_fx"
P=files/faditor/projects/emu-sprite-fx-0001
cat > /tmp/recipe.json <<'JSON'
{
  "name": "Emu tidy",
  "request": "list the markers",
  "steps": [ { "tool": "list_markers", "args": {} } ]
}
JSON
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb push /tmp/recipe.json /data/local/tmp/emu_recipe.json >/dev/null
adb shell "run-as $PKG mkdir -p $P files/joybot/recipes && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png && run-as $PKG cp /data/local/tmp/emu_recipe.json files/joybot/recipes/emu-tidy.json"
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id emu-sprite-fx-0001 >/dev/null
settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot editor
# Joybot's orb: top right of the Studio's top bar (upright phone)
tap_text "Joybot" >/dev/null 2>&1 || tap 1040 48
settle 6
shot chat
ok=0
for k in 1 2 3 4 5 6 7 8; do has "My recipes" && { ok=1; break; }; swipe 900 1900 200 1900 300; settle 1; done
if [ "$ok" = 1 ]; then res "PASS the My recipes chip shows"; else
    shot no_chip; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40 > "$OUT/chat.txt"
    res "FAIL no My recipes chip (is a Joy Creator folder chosen? then recipes are read from there; see chat.txt)"; exit 0; fi
tap_text "My recipes" >/dev/null 2>&1; settle 3
shot recipes_card
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40 > "$OUT/card.txt"
has "Emu tidy" && res "PASS the recipe's row shows (Emu tidy)" || res "FAIL no Emu tidy row"
if has "For new recordings"; then
    res "PASS the For new recordings chip shows"
    tap_text "For new recordings" >/dev/null 2>&1; settle 3
    shot chip_on
    adb shell "run-as $PKG cat files/joybot/recipes/emu-tidy.json" > "$OUT/recipe_after.json"
    grep -q '"offerForNewRecordings": *true' "$OUT/recipe_after.json" \
        && res "PASS the chip saved offerForNewRecordings: true" || res "FAIL the file did not get offerForNewRecordings (recipe_after.json)"
    res "LOOK chip_on.png: the chip solid cyan, its words cut out"
else
    res "FAIL no For new recordings chip"
fi
