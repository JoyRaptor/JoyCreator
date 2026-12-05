# What's New and the update prompt (cc.joycreator.updates, FREE-1). (Sourced by run.sh.)
# The prompt appears for real only when a newer release exists, so the debug build previews it.
. "$HERE_LIB/lib_app.sh"
through_intro
NEW=cc.joycreator.updates.WhatsNewScreen
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }

adb shell am start -n "$PKG/$NEW" >/dev/null
settle 6
shot whats_new_top
dump whats_new_top
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
swipe 500 1500 500 500 400
settle 2
shot whats_new_scrolled
tap_text "Got it"
settle 3
shot after_got_it
echo "after Got it: $(front)"

adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/$NEW" --es preview_update stable >/dev/null
settle 12
shot update_stable
dump update_stable
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "=Close"
settle 2
shot update_stable_closed

# Opened on top of the running app, Got it must come back to where the person was.
adb shell am force-stop "$PKG"
launch_app
settle 8
shot app_before
adb shell am start -n "$PKG/$NEW" >/dev/null
settle 5
tap_text "Got it"
settle 4
shot app_after
echo "after Got it over the running app: $(front)"

adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/$NEW" --es preview_update beta >/dev/null
settle 8
shot update_beta
tap_text "Maybe Later"
settle 2
shot update_beta_closed
key 4
settle 5
shot back_as_first_screen
echo "Back from What's New as the only screen: $(front)"

echo "crash lines: $(adb logcat -d | grep -c 'FATAL EXCEPTION')"
