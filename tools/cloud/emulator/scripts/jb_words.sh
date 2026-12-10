# JoyBrush Words (W1-P037): the Text tool on the tool strip: type words, pick a TextLab look, they land on a new layer as paint.
# Starts JoyBrush directly (rooted shell; the activity is not exported). Every step dumps the screen's labels so the real
# names can be read from the run log and a phone-queue copy can tap by them.
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
echo "== Text tool"
tap 43 951; settle 3; shot words; list words 20
adb shell input text "Hello"; settle 2; shot words_typed; list words_typed 12
echo "== Pick a look"
tap_text "Pick a look" >/dev/null 2>&1 || echo "no Pick a look"
settle 4; shot looks; list looks 45
echo "== choose the first look"
dump looks2; first=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -v "^ |\|Cancel\|Words\|look" | head -1); echo "first row: $first"
tap 540 1100; settle 5; shot after_look; list after_look 30
echo "== any placing step"
for label in "Place" "Add" "Done" "Put on a layer" "Use"; do tap_text "$label" >/dev/null 2>&1 && { echo "tapped $label"; settle 4; break; }; done
shot after_place; list after_place 30
echo "== layers after"
tap 950 51; settle 3; shot layers_after; list layers_after 30
adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime" | head -5
echo "script done"
