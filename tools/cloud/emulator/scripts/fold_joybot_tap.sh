# Joybot lane (12-11): on the Z Fold's inner screen (1812x2176 at 420 dpi = 690x829 dp, upright) a tap on the lobby's
# Joybot opened no chat (Fold runs 353d/353e/fold-joybot-tap: the app stays in front, nothing changes). At that size
# the chat should stand inside the lobby as a panel along the bottom (ChatPlace BOTTOM). This sets the emulator to the
# Fold's size, opens the lobby with one project, taps Joybot by his label, and records the screen, the tree and the log.
# Checks are printed PASS/FAIL.
. "$HERE_LIB/lib_app.sh"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }
restore_size() { adb shell wm size reset; adb shell wm density reset; }
trap restore_size EXIT

adb shell wm size 1812x2176; adb shell wm density 420; settle 4
adb shell wm size; adb shell wm density

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
choose_folder || echo "choose_folder stopped early"
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 10
for label in "Start creating" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 14
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 10
shot lobby
dump lobby
python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "Joybot"

run_tap() {   # run_tap <tag>
    adb logcat -c
    if tap_text "=Joybot" >/dev/null; then echo "tapped Joybot ($1)"; else bad "$1: no node labelled Joybot"; return; fi
    settle 3
    shot "after_tap_$1"
    dump "after_tap_$1"
    adb logcat -d -v time > "$OUT/logcat_$1.txt"
    grep -E "AndroidRuntime|FATAL|ChatPane|RoomChat|JoybotOpen|ChatArrival|System.err|at com.fadcam" "$OUT/logcat_$1.txt" | head -40
    n=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "chat_input")
    adb shell "dumpsys activity top" | grep -E "chat|Chat" | head -10
    if grep -q "FATAL EXCEPTION" "$OUT/logcat_$1.txt"; then bad "$1: the app crashed"; fi
    if [ "${n:-0}" != "0" ]; then ok "$1: the chat opened ($n chat nodes)"; else bad "$1: no chat after the tap"; fi
}
run_tap fold_upright
key 4; settle 3
# The same at the size where it is known to work (the emulator's own), so the two can be told apart.
adb shell wm size reset; adb shell wm density reset; settle 4
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 10
run_tap own_size
echo "FOLD_JOYBOT_TAP: $PASS passed, $FAIL failed"
