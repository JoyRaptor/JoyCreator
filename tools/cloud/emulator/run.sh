#!/usr/bin/env bash
# Runs on the CI runner AFTER the emulator booted (reactivecircus/android-emulator-runner calls it).
# Environment: EMU_PROFILE (phone|tablet), EMU_SCRIPT (a name under scripts/). Output goes to emu-out/ (uploaded).
set -u
cd "$(dirname "$0")/../../.." || exit 1
HERE=tools/cloud/emulator
export OUT="$PWD/emu-out"
mkdir -p "$OUT"
exec > >(tee "$OUT/run.log") 2>&1

PKG=com.fadcam.beta
export PKG
adb() { command timeout "${ADB_TIMEOUT:-60}" adb "$@"; }
echo "profile=${EMU_PROFILE} script=${EMU_SCRIPT}"
adb devices
timeout 120 adb wait-for-device || { echo "emulator did not come up"; exit 1; }
adb shell getprop ro.build.version.sdk | tr -d '\r'

# Make the phone profile the Note 9 as the owner uses it: 1080x2220 at density 315 (about 548 dp wide upright).
if [ "${EMU_PROFILE}" = phone ]; then
    adb shell wm size 1080x2220
    adb shell wm density 315
fi
adb shell wm size; adb shell wm density
# A rooted shell lets scripts start non-exported activities and read the app's files.
adb root >/dev/null 2>&1 || true
sleep 3
adb wait-for-device
# The app's heap limit: the stock AVD gives an app 16 MB, which no phone does (TextLab ran out of memory on it).
# vm.heapSize in config.ini did not take on this AVD, so set the properties and restart the framework (zygote reads
# them at start). The line printed at the end is the proof: look for "heapgrowthlimit" in run.log.
adb shell setprop dalvik.vm.heapgrowthlimit 512m || true
adb shell setprop dalvik.vm.heapsize 768m || true
adb shell setprop dalvik.vm.heapstartsize 16m || true
adb shell setprop sys.boot_completed 0 || true   # so the wait below sees the NEW boot finish, not the old one
adb shell stop || true
sleep 3
adb shell start || true
sleep 10
for i in $(seq 1 90); do
    b=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    p=$(adb shell service check package 2>/dev/null | tr -d '\r')
    w=$(adb shell service check window 2>/dev/null | tr -d '\r')
    if [ "$b" = 1 ] && echo "$p" | grep -q "found" && ! echo "$p" | grep -q "not found" && echo "$w" | grep -q "found" && ! echo "$w" | grep -q "not found"; then break; fi
    sleep 3
done
sleep 5
adb wait-for-device
adb root >/dev/null 2>&1 || true
sleep 2
adb wait-for-device
if [ "${EMU_PROFILE}" = phone ]; then adb shell wm size 1080x2220; adb shell wm density 315; fi
echo "heap: growthlimit=$(adb shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r') heapsize=$(adb shell getprop dalvik.vm.heapsize | tr -d '\r')"
# No system file picker, so the app's required "choose the Joy Creator folder" step is skipped (the app skips it on
# a device with no folder picker). Harmless if the package is absent.
adb shell pm disable-user --user 0 com.android.documentsui 2>&1 || true
adb shell settings put secure immersive_mode_confirmations confirmed || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

adb install -r -g apk/app-debug.apk || { echo "INSTALL FAILED"; exit 1; }
adb shell dumpsys package "$PKG" | grep -E "versionName|lastUpdateTime" | head -2

# The helper library for the scripts.
. "$HERE/lib.sh"

# EMU_SCRIPT may name several scripts, comma separated: they run one after another on the same emulator, in the same
# installed app (so a later script sees what an earlier one left), each with its own folder under emu-out/.
FINAL=0
IFS=',' read -r -a NAMES <<< "${EMU_SCRIPT}"
for NAME in "${NAMES[@]}"; do
    SCRIPT="$HERE/scripts/${NAME}.sh"
    [ -f "$SCRIPT" ] || { echo "no such script: $SCRIPT"; ls "$HERE/scripts"; FINAL=1; continue; }
    if [ "${#NAMES[@]}" -gt 1 ]; then export OUT_BASE="$OUT"; OUT="$OUT_BASE/$NAME"; mkdir -p "$OUT"; else OUT_BASE="$OUT"; fi
    export OUT
    echo "=== script $NAME ==="
    START=$(date +%s)
    code=0
    timeout "${SCRIPT_TIMEOUT:-600}" bash -c ". '$HERE/lib.sh'; . '$SCRIPT'" || code=$?
    echo "script $NAME exit=$code after $(( $(date +%s) - START )) s"
    [ "$code" -ne 0 ] && FINAL=$code
    OUT="$OUT_BASE"; export OUT
done
code=$FINAL

ADB_TIMEOUT=60 adb logcat -d -v time > "$OUT/logcat.txt" 2>&1 || true
adb shell dumpsys battery | head -12 > "$OUT/battery.txt" 2>&1 || true
# The crash list, if any.
adb shell dumpsys dropbox --print data_app_crash 2>/dev/null | head -80 > "$OUT/crashes.txt" || true
exit $code
