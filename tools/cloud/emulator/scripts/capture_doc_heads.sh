# DOC-1: heading looks on a dark and a light page in Studio (a dark steel title used to be lost on Clean dark), and a tapped
# heading later in the film: the page glides there. Screenshots are the evidence.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest; N=zzTalk
adb shell pm grant "$PKG" android.permission.WRITE_EXTERNAL_STORAGE >/dev/null 2>&1
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb push "$HERE_LIB/doc_talk.md" "$F/$N.md" >/dev/null
adb shell am force-stop "$PKG"; launch_app; settle 9
tap_text "Studio" >/dev/null 2>&1; settle 4
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 10
tap_text "=Add" >/dev/null 2>&1; settle 3
tap_text "=Document" >/dev/null 2>&1 || tap_text "Document" >/dev/null 2>&1; settle 6
tap_text "$N" >/dev/null 2>&1; settle 25; shot drawer
pick() {   # pick <heading look> <page look> <shot>
    tap_text "$2" >/dev/null; settle 6; tap_text "$1" >/dev/null; settle 25; tap_text "$1" >/dev/null; settle 12
    tap_text "=Close" >/dev/null 2>&1 || key 4; settle 6; shot "$3"
    tap_text "$N" >/dev/null 2>&1; settle 8
}
pick "Dark Steel" "Clean dark" steel_on_dark
pick "Dark Steel" "Paper" steel_on_paper
pick "Chrome '84" "Paper" chrome_on_paper
dump last >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
