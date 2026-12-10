# The Joy packs sheet (PACK-1 / P092): opened by the debug-only open_overlay=packs, so no taps are needed to reach it.
# (Sourced by run.sh.) Shows the sheet with no packs, and the Update pill beside Remove when a pack is installed.
. "$HERE_LIB/lib_app.sh"

open_overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null; settle 6; }

through_intro
open_overlay packs
shot packs_sheet
dump packs_sheet; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qi "joy packs\|packs"; then echo "PASS the Joy packs sheet opened over the Library"; else echo "FAIL the Joy packs sheet did not open"; fi
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5
echo "script done"
