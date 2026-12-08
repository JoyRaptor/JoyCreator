# SAFE-1 owed item 5: TextLab "Save as" with the Joy Creator folder out of reach, then the folder comes back and the
# shelf is opened: the look must be in the folder. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
AWAY=/sdcard/Documents/JoyCreatorMoved
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
textlab() { adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 14; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
looks() { echo "== looks ($1):"; adb shell "find $F $AWAY /data/data/$PKG/files \( -iname '*Dark Steel*' -o -iname '*dark*steel*' \) 2>/dev/null" | tr -d '\r'; }

adb shell mkdir -p $F
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

adb shell am force-stop "$PKG"; settle 2
adb shell mv $F $AWAY
adb logcat -c
textlab; settle 30; shot textlab_no_folder
# the emulator draws TextLab very slowly (seconds per touch): keep the touches to three and wait after each
tap_text "More: background"; settle 40; shot more_sheet
tap_text "Save as a new look"; settle 40; shot name_ask
tap_text "=Save"; settle 40; shot after_save
looks "folder away"

adb shell am force-stop "$PKG"; settle 2
adb shell "rm -rf $F; mv $AWAY $F"
textlab; settle 60; shot folder_back
looks "folder back"
adb logcat -d | grep -i -E "LooksComeHome|brought home|TextLabPreviews|textlab" | head -15
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
