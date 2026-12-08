# SAFE-1 owed item 5: TextLab "Save as" with the Joy Creator folder out of reach, then the folder comes back and the
# shelf is opened: the look must be in the folder. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
AWAY=/sdcard/Documents/JoyCreatorMoved
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
textlab() { adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 14; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
looks() { echo "== looks ($1):"; adb shell "find $F $AWAY /data/data/$PKG/files -iname '*Kept*' 2>/dev/null" | tr -d '\r'; }

adb shell mkdir -p $F
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

adb shell am force-stop "$PKG"; settle 2
adb shell mv $F $AWAY
adb logcat -c
textlab; shot textlab_no_folder; list textlab_no_folder 20
tap_text "More: background"; settle 3; shot more_sheet
tap_text "Save as a new look"; settle 3; shot name_ask
adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 30); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "Kept"; settle 3
tap_text "=Save" || { key KEYCODE_BACK; settle 2; tap_text "=Save"; }
sleep 1; shot saved_toast; settle 5; shot after_save; list after_save 20
looks "folder away"

adb shell am force-stop "$PKG"; settle 2
adb shell "rm -rf $F; mv $AWAY $F"
textlab; settle 8; shot folder_back; list folder_back 30
looks "folder back"
adb logcat -d | grep -i -E "LooksComeHome|brought home|TextLabPreviews|textlab" | head -15
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
