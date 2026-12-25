# A language picked in the app is the whole app's: German picked on an English phone, then the app closed and Studio and
# a plain dialog opened straight away. Before 12-25 only the lobby's own screens spoke it.
. "$HERE_LIB/lib_app.sh"
through_intro; settle 2
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
P=com.fadcam.beta
bad=0
result() { if [ "$2" = 1 ]; then echo "PASS $1"; else echo "FAIL $1"; bad=1; fi; }
words() {   # words NAME: what is on the screen, pictured and written down
    shot "$1"
    adb shell "am broadcast -n $P/com.fadcam.debug.ViewTreeDumpReceiver --es out l.xml --ez all true --ez access true" >/dev/null
    adb exec-out run-as $P cat files/viewtree/l.xml > "$OUT/$1.xml"
    grep -o ' \(text\|content-desc\)="[^"]*"' "$OUT/$1.xml" | sed 's/^[^"]*"//;s/"$//' | grep . | sort -u | head -60 | tr '\n' '/' | cut -c1-900; echo
}
has() { result "$1: $3" "$(grep -q "$2" "$OUT/$3.xml" && echo 1 || echo 0)"; }
adb shell am force-stop $P; sleep 1
adb shell am start -W -n $P/com.fadcam.MainActivity --es debug_language de >/dev/null; settle 8
words lobby_german
adb shell am force-stop $P; sleep 1
adb shell am start -W -n $P/com.fadcam.fadrec.ui.ProjectNamingDialogActivity >/dev/null; settle 6
words dialog
has "A plain dialog speaks German after a fresh start" 'Gib deinem Projekt' dialog
adb shell am force-stop $P; sleep 1
adb shell am start -W -n $P/com.fadcam.ui.RoomDoorActivity -e room studio-new >/dev/null; settle 12
words studio
has "Studio speaks German after a fresh start" 'Teilen\|Löschen\|Projekt' studio
adb shell am force-stop $P; sleep 1
adb shell am start -W -n $P/com.fadcam.MainActivity --es debug_language en >/dev/null; settle 8
words lobby_english_again
adb shell am start -W -n $P/com.fadcam.fadrec.ui.ProjectNamingDialogActivity >/dev/null; settle 6
words dialog_english_again
has "English again when English is picked" 'Name your project' dialog_english_again
exit $bad
