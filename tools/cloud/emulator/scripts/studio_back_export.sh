# Studio Back after an export (12-05 Note 9 report: the editor ignored the Back key and its back arrow, on a project
# that had just been exported). Seed a picture project, export it, then with the finished export screen up: tap the
# top-left arrow, press Back, and log which window has focus and what is on screen after each.
. "$HERE_LIB/lib_app.sh"
focus() { echo "focus[$1]: $(adb shell dumpsys window 2>/dev/null | grep -m1 -E 'mCurrentFocus' | tr -d '\r')"; }
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
# exports go to the Joy Creator folder: make it first (Setup > Joy Creator folder), then the project
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3   # leave the folder page and Setup for the lobby
shot lobby
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot start; focus start
# the export button (top bar, right of the title)
tap_text "Export" || tap 953 47
settle 3; shot export_sheet; listing export_sheet 50
tap_text "=Export" || tap_text "Export video" || tap_text "Start export"
settle 3; shot export_started; listing export_started 30
for i in $(seq 1 30); do
    dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Done" | grep -qv '^0$' && break
    sleep 4
done
settle 2; shot export_done; focus export_done; listing export_done 30
adb logcat -c
tap 47 47; settle 2; shot arrow_tapped; focus arrow_tapped; listing arrow_tapped 15
key 4; settle 1; shot back1; focus back1; listing back1 15
settle 3
key 4; settle 1; shot back2; focus back2
key 4; settle 3; shot back3; focus back3
settle 3
key 4; key 4; settle 3; shot back_double; focus back_double
adb logcat -d | grep -E "FaditorEditor|FATAL|AndroidRuntime|ANR" | tail -40
echo "script done"
