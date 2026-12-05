# PAPER-PICKS (owner, 12-05): with a real Joy Creator folder chosen, open JoyBrush's Paper sheet, flag papers (the paper
# here and three cards), filter to Only flagged, check Supplies/Papers/Paper picks.json in the folder, open Share, and
# see the flags come back after the app is stopped and opened again.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2

open_paper() {
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
    settle 12
    # The Paper circle sits in the layer column, which remembers whether it was open.
    if ! tap_text "Paper — tap to change" >/dev/null 2>&1; then
        tap_text "=Layers" >/dev/null 2>&1; settle 3
        tap_text "Paper — tap to change" >/dev/null 2>&1
    fi
    settle 5
}
open_paper
shot sheet_before
dump sheet_before
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "flag|picks|paper" | head -30

tap_text "Flag this paper: Keep" && settle 2
shot here_keep
tap_text "Flag White paper, lightly crumpled" && settle 1
for i in 1 2; do tap_text "Flag White paper, firmly crumpled" && settle 1; done
for i in 1 2 3; do tap_text "Flag Rice paper, white" && settle 1; done
settle 2
shot four_flags
dump four_flags
tap_text "Only flagged" && settle 2
shot only_flagged
dump only_flagged
tap_text "Only flagged" && settle 2

settle 3
echo "--- Supplies/Papers/Paper picks.json in the folder"
adb shell cat "'/sdcard/Documents/JoyCreatorTest/Joy Creator/Supplies/Papers/Paper picks.json'" 2>/dev/null \
  || adb shell find /sdcard/Documents -name "'Paper picks.json'"
adb shell find /sdcard/Documents -name "'Paper picks*'" | while read -r f; do
    echo "found: $f"; adb shell cat "'$f'" | tee "$OUT/paper_picks_in_folder.json"
done
echo "--- the app's private copy"
adb shell cat /data/data/$PKG/files/paper-picks.json | tee "$OUT/paper_picks_private.json"

tap_text "Share my paper picks" && settle 4
shot share_sheet
key 4; settle 2

# Stop the app and open the sheet again: the flags come back from the file.
key 4; settle 1
adb shell am force-stop "$PKG"; settle 3
open_paper
shot sheet_after_restart
dump sheet_after_restart
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "flag" | head -20
