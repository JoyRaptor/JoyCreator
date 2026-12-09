# PACK-1 + BRUSH-IMPORT: make a pack holding one brush, open it as a file, Install, and find the brush on JoyBrush's
# Imported shelf; then remove the pack and look again. Sourced by run.sh (cwd = the repo, so make_pack.py is there).
. "$HERE_LIB/lib_app.sh"
rm -rf /tmp/pk && mkdir -p /tmp/pk/brushes
cat > /tmp/pk/joypack.json <<'J'
{"format":"joy.pack/1","id":"agent.test-ink","name":"TEST ink pack","author":"agent","version":"1.0",
 "contents":[{"socket":"brush","file":"brushes/Test Pack Quill.brush.json"}]}
J
cat > "/tmp/pk/brushes/Test Pack Quill.brush.json" <<'J'
{"format":"joybrush.brush","version":1,"id":"agent.quill","name":"Test Pack Quill","size":{"base":28}}
J
python3 -I tools/joypack/make_pack.py /tmp/pk /tmp/test_ink.joypack
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
shot after_folder
adb push /tmp/test_ink.joypack /sdcard/Download/test_ink.joypack >/dev/null
adb shell am start -n "$PKG/cc.joycreator.textlab.PackOpenActivity" -a android.intent.action.VIEW -d file:///sdcard/Download/test_ink.joypack -t application/octet-stream >/dev/null
settle 7; shot pack_ask
tap_text "=Install" || tap_text "Install"; settle 6; shot pack_installed
echo "== pack folder"; adb shell "find /sdcard/Documents/JoyCreatorTest -path '*Packs*'" | head
tap_text "=OK" >/dev/null 2>&1; tap_text "=Done" >/dev/null 2>&1; settle 2
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot jb_canvas
tap_text "tap again for the brushes" >/dev/null 2>&1; settle 3
shot jb_shelf; dump jb_shelf
tap_text "Imported" || echo "NO Imported shelf button"
settle 3; shot jb_imported; dump jb_imported
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Test Pack Quill"
tap_text "Test Pack Quill" || echo "PACK BRUSH NOT LISTED"
settle 3; shot jb_pack_brush_chosen
echo "== a not-a-brush file is refused in plain words (checked on the Note 9 12-05); open pack manager and remove"
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay library >/dev/null; settle 10
shot library
dump library; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
tap_text "Options" >/dev/null 2>&1 || tap_text "More" >/dev/null 2>&1; settle 3; shot library_menu
tap_text "Joy packs"; settle 4; shot packs_list; dump packs_list
tap_text "Remove"; settle 4; shot packs_after_remove
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
