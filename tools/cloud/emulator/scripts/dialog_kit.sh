# UI-DIALOGS kit: every archetype on the bench (DialogBenchActivity, debug only), upright and sideways.
# Shots: <kind>_up.png, <kind>_side.png; menu_<up|side>_burst1..8 (Joybot's reach beside the rows: what moves between
# frames is him); rotation.txt proves each shot's screen shape. The emulator is API 29, so this shows the older-Android SOLID card (no blur);
# the glass look needs Android 12+ (the Note 9 is Android 10 too: glass is checked on the tablet).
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
  for k in yes_no delete warn error notice export name fork long undo banner menu list multi; do
    adb shell am force-stop "$PKG"
    # The bench turns itself (--es side): a phone's home screen is held upright, so the system rotation alone left
    # the phone's "side" shots upright (12-04 runs). The rotation setting stays too, for the tablet.
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" --es side "$side" >/dev/null
    settle $([ "$side" = 0 ] && echo 7 || echo 6)   # the sideways pass runs warm: 6 s is enough
    echo "${k}_${name}: $(adb shell wm size | tr -d '\r' | tail -1) $(adb shell dumpsys window displays | grep -m1 -o 'cur=[0-9]*x[0-9]*')" >> "$OUT/rotation.txt"
    snap "${k}_${name}"
    # Upright only: the tablet ran out of its 10 minutes with the sideways bursts too (run 47433810760).
    if [ "$k" = menu ] && [ "$side" = 0 ]; then for i in 1 2 3 4 5 6 7 8; do sleep 0.4; snap "menu_${name}_burst$i"; done; fi
    adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1 && adb shell cat /sdcard/d.xml > "$OUT/${k}_${name}.xml"
  done
done
adb shell am force-stop "$PKG"
adb logcat -d -s DialogBench AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
exit 0
