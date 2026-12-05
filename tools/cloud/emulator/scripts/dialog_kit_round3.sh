# UI-DIALOGS round 3 (steps 3 and 7) on the bench (DialogBenchActivity, debug only), upright and sideways:
# JoyBrush's messages and questions through the bridge (jb_note with its Paste pill, jb_refuse, jb_menu, jb_unopened)
# and the app's slide-up sheets in the kit's card (sheet_name with Joybot perched on its edge, sheet_picker).
# API 29 emulator: the solid card, as on older Android (sheets are always solid).
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
snap() { local f="$OUT/$1.png"; adb exec-out screencap -p > "$f"; echo "snap $f ($(stat -c %s "$f") bytes)"; [ -s "$f" ] || { rm -f "$f"; dead_device "snap $1"; }; }
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 4; }
adb logcat -c
for side in 0 1; do
  rot $side
  name=$([ $side = 0 ] && echo up || echo side)
  for k in jb_note jb_refuse jb_menu jb_unopened sheet_name sheet_picker; do
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" --es side "$side" >/dev/null
    settle $([ "$side" = 0 ] && echo 7 || echo 6)
    snap "${k}_${name}"
    adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1 && adb shell cat /sdcard/d.xml > "$OUT/${k}_${name}.xml"
  done
done
adb shell am force-stop "$PKG"
adb logcat -d -s DialogBench JoyBrush AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
exit 0
