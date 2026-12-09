# CLOUD-JOBS 12-08: layout checks of the 12-03 cloud jobs that need a turned or wide screen (never done on the Note 9,
# whose rotation lock is the owner's). Shots only; judged by eye.
#   bars_*      Home upright, sideways, upright again: top bar and bottom dock keep their insets (job 19, BarPadding)
#   icons_*     Settings > Appearance > App icon: only the app's own art (AppIconChoices)
#   puppet_*    a picture with two pins, Puppet drawer upright then sideways: opens short in landscape (PuppetDrawerPeek);
#               on the tablet profile the drawer sits in the side column beside the picture (DrawerPlace)
. "$HERE_LIB/lib_app.sh"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
rot() {
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "$1"
    settle 6
}
# screen size now (changes with rotation)
size() { adb shell wm size | tail -1 | sed 's/.*: //' | tr -d '\r'; }

# 1. bars on Home
through_intro
settle 3
rot 0; shot bars_1_up
rot 1; shot bars_2_side
rot 0; shot bars_3_up_again

# 2. app icon choices
tap_text "Settings" >/dev/null 2>&1 || tap_text "Setup" >/dev/null 2>&1; settle 3
tap_text "Appearance" >/dev/null 2>&1; settle 3
tap_text "App icon" >/dev/null 2>&1 || tap_text "Launcher icon" >/dev/null 2>&1; settle 3
shot icons_1_sheet
dump icons_1_sheet
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
swipe 540 1800 540 600 400; settle 2
shot icons_2_scrolled
key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 2

# 3. puppet drawer, upright then sideways
seed_picture_project || { echo "seed failed"; exit 1; }
S=$(size); W=${S%x*}; H=${S#*x}
CX=$((W / 2)); CY=$((H * 40 / 100))
echo "screen $S, centre $CX,$CY"
hold "$CX" "$CY" 1100; settle 3
shot puppet_0_held
dump puppet_0_held
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "Puppet" >/dev/null 2>&1 || tap 718 39
settle 3
tap_text "Pin tool" >/dev/null 2>&1; settle 1
tap "$CX" "$((CY + 120))"; settle 2
tap "$CX" "$((CY + 370))"; settle 2
shot puppet_1_up_two_pins
dump puppet_1_up_two_pins
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
rot 1
shot puppet_2_side
dump puppet_2_side
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
# close and reopen the drawer sideways, so the peek height is the first placement, not a carried-over one
key KEYCODE_BACK; settle 2
S=$(size); W=${S%x*}; H=${S#*x}
hold "$((W / 2))" "$((H / 2))" 1100; settle 3
tap_text "Puppet" >/dev/null 2>&1; settle 3
shot puppet_3_side_reopened
dump puppet_3_side_reopened
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
rot 0
shot puppet_4_up_again
