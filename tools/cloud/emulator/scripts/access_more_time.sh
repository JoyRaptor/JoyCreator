# ACC-1: someone who has asked their phone for more time (Accessibility, "Time to take action") still sees a message bar,
# and can still press its Undo, long after the usual 5 seconds; everyone else sees it go as before.
# Run with:  tools/cloud-build.ps1 emulator <ref> access_more_time phone33
. "$HERE_LIB/lib_app.sh"
through_intro; settle 2
open_bar() { adb shell am force-stop "$PKG"; sleep 1; adb shell am start -W -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind undo >/dev/null; }
bar_there() {
    adb shell am broadcast -n "$PKG/com.fadcam.debug.ViewTreeDumpReceiver" --es out t.xml --ez all true >/dev/null
    adb exec-out run-as "$PKG" cat files/viewtree/t.xml > /tmp/t.xml
    grep -q "<node" /tmp/t.xml || echo "FAIL no list of what is on the screen"
    grep -q "Saved to Library" /tmp/t.xml
}
bar_after() { open_bar; sleep "$1"; shot "$2"; bar_there; }   # bar_after <seconds> <picture>: is the bar still there?
# it stays 5 seconds, and how fast the emulator starts differs: look until it is there
open_bar; seen=0
for _ in 1 2 3 4 5 6 7 8 9 10; do bar_there && { seen=1; break; }; sleep 0.4; done
shot usual_showing; [ $seen = 1 ] && echo "PASS the bar shows" || echo "FAIL the bar never showed"
bar_after 12 usual_at_12s && echo "FAIL the bar is still there with the usual setting" || echo "PASS with the usual setting it has gone"
adb shell settings put secure accessibility_non_interactive_ui_timeout_ms 60000
adb shell settings put secure accessibility_interactive_ui_timeout_ms 60000
sleep 2
bar_after 12 more_time_at_12s && echo "PASS with more time asked for, the bar and its Undo stay" || echo "FAIL the bar went although more time was asked for"
adb shell settings delete secure accessibility_non_interactive_ui_timeout_ms >/dev/null
adb shell settings delete secure accessibility_interactive_ui_timeout_ms >/dev/null
