# JoyBrush Words (W1-P037): Joybot > Layers > Words, type words, pick a TextLab look, they land on a new layer as paint.
# Starts JoyBrush directly (rooted shell; the activity is not exported). Every step dumps the screen's labels so the real
# names can be read from the run log and a phone-queue copy can tap by them.
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
shot canvas; echo "== canvas"; list canvas 40
echo "== Joybot"
tap_text "Joybot" >/dev/null 2>&1 || tap_text "Open Joybot" >/dev/null 2>&1 || echo "no Joybot by text"
settle 3; shot joybot; list joybot 40
echo "== Layers"
tap_text "Layers" >/dev/null 2>&1 || echo "no Layers"
settle 3; shot layers; list layers 40
echo "== Words"
tap_text "Words" >/dev/null 2>&1 || echo "no Words"
settle 3; shot words; list words 40
adb shell input text "Hello"; settle 2; shot words_typed; list words_typed 30
for label in "Place" "Add" "Done" "Put on a layer"; do tap_text "$label" >/dev/null 2>&1 && { echo "tapped $label"; settle 4; break; }; done
shot after_place; list after_place 30
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5
echo "script done"
