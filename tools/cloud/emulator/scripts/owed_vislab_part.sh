# SAFE-a (6): a VisLab part saved while the Joy Creator folder is away waits in the app's own folder and reaches the
# Joy Creator folder when it is back. The folder is made "away" by renaming it.
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
F=/sdcard/Documents/JoyCreatorTest
adb shell find $F -maxdepth 3 | head -30
adb shell mv $F /sdcard/Documents/OwedAway
open_room vislab; settle 15; shot v_open; listing v_open 60
tap_text "=Edit" >/dev/null 2>&1; settle 8; shot v_edit; listing v_edit 80
has "Save as a part" || { swipe 540 1900 540 1000 400; settle 3; shot v_scrolled; }
if tap_text "Save as a part" >/dev/null 2>&1; then
    settle 3; shot v_name; listing v_name 20
    tap_text "=Save" >/dev/null 2>&1; settle 6; shot v_saved
    own=$(adb exec-out run-as "$PKG" ls files/vislab/looks 2>/dev/null); echo "own folder while away: $own"
    echo "$own" | grep -q vispart && pass "SAFE-a6 the part waits in the app's own folder" || fail "SAFE-a6 no part in the app's own folder"
    adb shell mv /sdcard/Documents/OwedAway $F
    open_room vislab; settle 25; shot v_back
    there=$(adb shell find $F -name '*.vispart.json'); echo "in the folder: $there"
    [ -n "$there" ] && pass "SAFE-a6 the part reached the Joy Creator folder" || fail "SAFE-a6 the part did not reach the folder"
    echo "own folder after: $(adb exec-out run-as "$PKG" ls files/vislab/looks 2>/dev/null)"
    adb logcat -d | grep -E "VisLookFiles|VisLabSession" | tail -15
else fail "SAFE-a6 no 'Save as a part' button (see v_*)"; fi
