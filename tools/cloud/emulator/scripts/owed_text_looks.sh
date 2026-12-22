# W1-P017: the Saved looks row on the text drawer (save a look, its chip shows).
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
seed_project TEST-p017 "TEST p017" "$three_titles"
open_studio TEST-p017
# double-tap a title in the preview to open its drawer
adb shell "input tap 540 1043 & sleep 0.12; input tap 540 1043"; settle 3
tap_text "=Got it" >/dev/null 2>&1; settle 1
has "Saved looks" || { adb shell "input tap 540 1043 & sleep 0.12; input tap 540 1043"; settle 5; }
shot p017_drawer; listing p017_drawer 90
has "Saved looks" || { tap_text "=MORE" >/dev/null 2>&1 || tap_text "MORE" >/dev/null 2>&1 || tap 540 440; settle 4; }
key 4; settle 2    # the keyboard, so the drawer can be scrolled
has "Saved looks" || { shot p017_more; listing p017_more 90; }
for i in 1 2 3 4 5 6; do has "Saved looks" && break; swipe 540 900 540 420 500; settle 2; done
shot p017_looks; listing p017_looks 90
if has "Saved looks"; then
    pass "P017 the text drawer has a Saved looks row"
    tap_text "Save look" >/dev/null 2>&1; settle 3; shot p017_name
    adb shell input text qz; settle 20; shot p017_typed; if adb shell dumpsys input_method | grep -q "mInputShown=true"; then tap 946 1416; else tap 946 1974; fi; settle 8; shot p017_saved
    # saving rebuilds the drawer folded: open it again and look for the chip
    # for the picture: shut the drawer and open it again the way it was opened the first time
    tap 1035 39; settle 6
    adb shell "input tap 540 1043 & sleep 0.12; input tap 540 1043"; settle 3
    tap_text "=Got it" >/dev/null 2>&1; settle 1
    has "Saved looks" || { adb shell "input tap 540 1043 & sleep 0.12; input tap 540 1043"; settle 5; }
    has "Saved looks" || { tap_text "=MORE" >/dev/null 2>&1 || tap_text "MORE" >/dev/null 2>&1 || tap 540 440; settle 4; }
    key 4; settle 2    # the keyboard, so the drawer can be scrolled
    has "Saved looks" || { shot p017_more; listing p017_more 90; }
    for i in 1 2 3 4 5 6; do has "Saved looks" && break; swipe 540 900 540 420 500; settle 2; done
    swipe 538 462 538 1300 1200; settle 6; key 4; settle 3; shot p017_unfolded; swipe 540 900 540 500 500; settle 3
    shot p017_chip; listing p017_saved 90
    has "qz" && pass "P017 the saved look is a chip" || fail "P017 no chip after Keep"
else fail "P017 no Saved looks row"; fi
