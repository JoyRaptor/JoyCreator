# BUI-d item 7 (12-16): the symmetry pill (x2 / Mirror / Overlap / Symmetry) must not overlap the top bar's labels.
# Starts JoyBrush directly. Symmetry on from Tools, a shot upright; Radial symmetry, a shot; then sideways. Judge by eye.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"' EXIT
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas
sym() {   # $1 = row, $2 = tag
    tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
    tap_text "=$1" >/dev/null 2>&1 || tap_text "$1" >/dev/null 2>&1 || { echo "no row $1"; list "tools_$2"; }
    settle 3
    dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Tools" | grep -qv '^0$' && { tap_text "=Tools" >/dev/null 2>&1; settle 2; }
    shot "$2"; list "$2" 40
}
sym "Symmetry" symmetry_up
sym "Radial symmetry" radial_up
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 5
shot radial_side; list radial_side 40
adb logcat -d | grep -E "FATAL EXCEPTION" | head -3
echo "script done"
