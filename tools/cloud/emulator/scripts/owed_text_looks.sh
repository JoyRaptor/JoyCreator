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
for i in 1 2 3 4; do has "Saved looks" && break; swipe 540 1900 540 1300 400; settle 2; done
shot p017_looks; listing p017_looks 90
if has "Saved looks"; then
    pass "P017 the text drawer has a Saved looks row"
    tap_text "Save look" >/dev/null 2>&1; settle 3; shot p017_name
    adb shell input text TESTlook; settle 2; tap_text "=Keep" >/dev/null 2>&1; settle 3; shot p017_saved
    has "TESTlook" && pass "P017 the saved look is a chip" || fail "P017 no chip after Keep"
else fail "P017 no Saved looks row"; fi
