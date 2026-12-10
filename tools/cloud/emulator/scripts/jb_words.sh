# JoyBrush Words (W1-P037): the Text tool on the tool strip: type words, pick a TextLab look, they land on a new layer as paint.
# Starts JoyBrush directly (rooted shell; the activity is not exported). Dialog labels (read from the first runs): field
# "Your words", look chips "Dark Steel" / "Chrome '84" / "Gold Crown" / "Neon Bar", buttons "Cancel" and "Place".
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 10
echo "== Text tool"
tap_text "Text: type words" >/dev/null 2>&1 || tap 43 951
settle 3; shot words
adb shell input text "Joy"; settle 2
echo "== choose a look"
tap_text "Gold Crown" >/dev/null 2>&1 || echo "no Gold Crown chip"
settle 3; shot look_chosen; list look_chosen 14
echo "== Place"
tap_text "Place" >/dev/null 2>&1 || echo "no Place"
settle 6; shot after_place_text; list after_place_text 6
echo "== Place again by position (button at 864..1029 x 1375..1458 with the keyboard up)"
tap 946 1418; settle 8; shot after_place; list after_place 20
adb logcat -d | grep -i -E "JoyBrush.*(text|words|place)|JbText|TextTool" | tail -8
echo "== tap the canvas in case the words wait for a drop"
tap 540 1000; settle 6; shot after_drop
echo "== Undo state and layers"
tap 950 51; settle 3; shot layers_after; list layers_after 30
adb logcat -d | grep -E "FATAL EXCEPTION" | head -5
echo "script done"
