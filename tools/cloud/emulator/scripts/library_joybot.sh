# BOT2-d: the Library has Joybot's orb in its dock, and tapping it opens his chat about the Library (room LIBRARY).
# Opens the Library through the debug-only RoomDoorActivity, finds the orb by its label, taps it, and checks that
# ChatAssistantActivity is in front. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }

through_intro
settle 4
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library >/dev/null
settle 6
shot library
dump library
n=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Joybot: find, tidy")
if [ "${n:-0}" != "0" ]; then say "PASS the Library's dock shows Joybot's orb"; else say "FAIL no Joybot orb in the Library (library.png)"; fi
tap_text "Joybot: find, tidy" >/dev/null
settle 6
shot library_joybot
top=$(adb shell "dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'")
echo "top: $top"
case "$top" in
    *ChatAssistantActivity*) say "PASS the orb opened Joybot's chat" ;;
    *) say "FAIL the orb did not open Joybot's chat (library_joybot.png)" ;;
esac
dump library_chat
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
