# A drawing's earlier versions go to Trash with it and come back with it (12-23), in a real folder picked with Android's
# own picker: draw in JoyBrush twice, move the drawing to Trash in the Library, put it back, open the app again.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
JC=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p $JC
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
room() { adb shell am force-stop "$PKG" >/dev/null 2>&1; adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 15; }
add_layer() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add a layer above" | grep -qv '^0$' || { tap_text "=Layers"; settle 3; }; tap_text "Add a layer above" || say "FAIL no add-layer button"; settle 3; }
own() { adb shell "find /sdcard/Android/data/$PKG/files/joybrush/recent -name '*.joybrush' 2>/dev/null" | tr -d '\r' | grep -c .; }
under() { adb shell "find '$JC/.joycreator/$1' -name '*.joybrush' 2>/dev/null" | tr -d '\r' | grep -c .; }
files() { echo "-- $1: app $(own), Versions $(under Versions), Trash $(under Trash), Trash versions $(under 'Trash versions')" | tee -a "$OUT/result.txt"; adb shell "find $JC /sdcard/Android/data/$PKG/files/joybrush -type f" | tr -d '\r' > "$OUT/files_$1.txt"; }

room; add_layer; settle 40; room; add_layer; settle 40
adb shell input keyevent 3; settle 8
files drawn
A=$(own); V=$(under Versions)
[ "$A" -gt 0 ] && say "PASS the drawing has earlier versions ($A in the app, $V in the folder)" || say "FAIL no earlier version to begin with"

adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 6; shot library
hold 270 440 1300; settle 4; shot sheet
tap_text "Move to Trash" >/dev/null 2>&1; settle 2
tap_text "Tap again" >/dev/null 2>&1; settle 10; shot after_trash
files trashed
W=$(under 'Trash versions')
[ "$(under Trash)" = 1 ] && say "PASS the drawing is in Trash" || say "FAIL the drawing is not in Trash"
[ "$W" -ge "$A" ] && [ "$W" -ge $((A + V)) ] && say "PASS every earlier version is there with it ($W)" || say "FAIL $W versions in Trash, $A + $V before"
[ "$(own)" = 0 ] && [ "$(under Versions)" = 0 ] && say "PASS none left outside Trash" || say "FAIL versions left outside Trash"

adb shell am force-stop "$PKG"; settle 3; launch_app; settle 8
tap_text "Setup" >/dev/null 2>&1; settle 4
tap_text "=Trash" >/dev/null 2>&1; settle 5; shot trash
tap 270 440; settle 3; shot trash_item
for label in "Put back" "Restore"; do tap_text "$label" >/dev/null 2>&1 && { echo "tapped $label"; settle 8; break; }; done
shot after_put_back
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 8
tap_text "Open the library" >/dev/null 2>&1; settle 15; shot library_again
files back
[ "$(under Versions)" -ge "$W" ] && [ "$(under 'Trash versions')" = 0 ] && say "PASS they came back to the folder" || say "FAIL they did not all come back to the folder"
[ "$(own)" -gt 0 ] && say "PASS JoyBrush has them again ($(own))" || say "FAIL JoyBrush does not have them again"
adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q "$PKG" && say "FAIL a crash" || say "PASS no crash"
! grep -q "^FAIL" "$OUT/result.txt"
