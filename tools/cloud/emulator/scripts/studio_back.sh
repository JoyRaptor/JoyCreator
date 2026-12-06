# Studio Back (12-05 report): on the Note 9 the editor ignored the Back key and its own back arrow.
# Seed a picture project, then press Back and the close arrow in each state and log which window has focus.
. "$HERE_LIB/lib_app.sh"
focus() { echo "focus[$1]: $(adb shell dumpsys window 2>/dev/null | grep -m1 -E 'mCurrentFocus' | tr -d '\r')"; }
editor_ui() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot start
focus start
editor_ui start
adb logcat -c
# 1: one Back (a drawer or selection closes, or "Press again to exit editor")
key 4; settle 1; shot back1; focus back1
settle 3
# 2: one Back again, after the double-press window
key 4; settle 1; shot back2; focus back2
settle 3
# 3: the close arrow: "Close Editor?" should show
tap_text "=Close" || tap_text "Close" || tap_text "close"
settle 2; shot close_tapped; focus close_tapped; editor_ui close_tapped
# 4: Back dismisses that dialog
key 4; settle 2; shot close_dismissed; focus close_dismissed
# 5: two quick Backs leave the editor
key 4; key 4; settle 3; shot double_back; focus double_back
adb logcat -d | grep -E "FaditorEditor|OnBackPressed|FATAL|AndroidRuntime|ANR" | tail -40
echo "script done"
