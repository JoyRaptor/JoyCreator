# P100 light mode (W1-P100a): the moon / sun / phone switch and the restart. Pictures:
#   dark_lobby, dark_appearance   before: dark (the default), the new row under Theme with the moon chosen
#   asked                         the sun tapped: the restart question
#   light_lobby, light_appearance after Restart now: the palette is light (only code-drawn parts follow until step 3, XML)
#   warm_appearance               Warm off-white chosen, restarted
#   back_dark                     the moon again, restarted: dark as before
# RESULT lines say what was stored at each step. (Sourced by run.sh; needs lib.sh + lib_app.sh.)
. "$HERE_LIB/lib_app.sh"

front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
tap_nth() { dump; local xy; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" "$2") && [ -n "$xy" ] && { echo "tap $1 #$2 at $xy"; tap $xy; }; }
appearance() {
    tap_text "Setup" >/dev/null 2>&1; settle 4
    tap_text "=Appearance" >/dev/null 2>&1; settle 3
    tap_text "Theme, language and icon" || tap_nth "=Appearance" 1 || echo "no Appearance row"
    wait_for "=Language" 15 || echo "Appearance page did not open"
    settle 1
}
stored() { adb shell "run-as $PKG cat shared_prefs/studio_mode.xml" 2>/dev/null | tr -d '\r' | grep -o '<string name="[a-z]*">[^<]*' | sed 's/<string name="//; s/">/=/' | tr '\n' ' '; }
restart_yes() {
    wait_for "Restart now" 10 || { echo "RESULT FAIL no restart question"; return 1; }
    shot "$1"
    tap_text "Restart now"; settle 10
    echo "after restart: $(front)"
}

through_intro; settle 3
shot dark_lobby
appearance
dump dark_appearance; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "light|dark|phone|white" | head -10
shot dark_appearance
echo "RESULT stored before: '$(stored)' (empty = dark, the default)"

tap_text "=Light" || echo "RESULT FAIL no sun button (hover label Light)"
settle 2
restart_yes asked
echo "RESULT stored after the sun: $(stored)"
through_intro; settle 3
shot light_lobby
appearance; shot light_appearance
dump light_appearance; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "paper|warm|white" | head -6

tap_text "=Warm off-white" || echo "RESULT FAIL no Warm off-white chip"
settle 2
restart_yes asked_warm
echo "RESULT stored after warm: $(stored)"
through_intro; settle 3
appearance; shot warm_appearance

tap_text "=Dark" || echo "RESULT FAIL no moon button (hover label Dark)"
settle 2
restart_yes asked_dark
echo "RESULT stored after the moon: $(stored)"
through_intro; settle 3
shot back_dark
