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
# SH1-a: a Play build names its own package (cc.joycreator.app), written by the workflow beside the APK
[ -s apk/pkg.txt ] && PKG=$(tr -d '\r\n ' < apk/pkg.txt)
export PKG
adb() { command timeout "${ADB_TIMEOUT:-60}" adb "$@"; }
echo "profile=${EMU_PROFILE} script=${EMU_SCRIPT}"
adb devices
timeout 120 adb wait-for-device || { echo "emulator did not come up"; exit 1; }
adb shell getprop ro.build.version.sdk | tr -d '\r'

# Make the phone profile the Note 9 as the owner uses it: 1080x2220 at density 315 (about 548 dp wide upright).
if [ "${EMU_PROFILE}" = phone ] || [ "${EMU_PROFILE}" = phone33 ]; then
    adb shell wm size 1080x2220
    adb shell wm density 315
fi
adb shell wm size; adb shell wm density
# A rooted shell lets scripts start non-exported activities and read the app's files.
adb root >/dev/null 2>&1 || true
sleep 3
adb wait-for-device
# The app's memory (12-23). The workflow asks for 512 MB, but now and then Android starts before the emulator has handed it
# that setting, and every app on that boot gets the bare default of 16 MB: whatever such a run says is worthless (run
# 51344008896: cut and copy "failed"). The setting can also arrive late and read well, so what Android's parent process
# really got is measured (its heap is mapped at up to twice the limit). A short one is restarted with the setting in place.
heap_mapped_mb() {
    adb shell 'cat /proc/$(pidof zygote64 | cut -d" " -f1)/maps' 2>/dev/null | tr -d '\r' | python3 -c '
import sys
mb = 0
for l in sys.stdin:
    if "dalvik-main space" in l:
        a, b = l.split()[0].split("-"); mb += (int(b, 16) - int(a, 16)) >> 20
print(mb)'
}
restart_with_memory() {   # one shell call: the framework going down must not take the "start" with it
    adb shell "setprop dalvik.vm.heapgrowthlimit $1; setprop dalvik.vm.heapsize $1; setprop sys.boot_completed 0; stop; start"
    local i
    for i in $(seq 1 60); do
        [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell service check package | grep -q ': found' && break
        sleep 3
    done
    sleep 15
    adb shell wm dismiss-keyguard || true; adb shell input keyevent 82 || true; sleep 3
}
MAPPED=$(heap_mapped_mb)
echo "app memory: heap mapped ${MAPPED:-0} MB, setting '$(adb shell getprop dalvik.vm.heapsize | tr -d '\r')'"
if [ "${MAPPED:-0}" -gt 0 ] && [ "$MAPPED" -lt 400 ]; then
    echo "app memory: far below a phone's; restarting Android with 512 MB"
    restart_with_memory 512m
    MAPPED=$(heap_mapped_mb)
    echo "app memory: heap mapped ${MAPPED:-0} MB after the restart"
    if [ "${MAPPED:-0}" -lt 400 ]; then echo "BAD EMULATOR: apps get too little memory, nothing was tested. Start the run again."; exit 1; fi
fi
# No system file picker, so the app's required "choose the Joy Creator folder" step is skipped (the app skips it on
# a device with no folder picker). Harmless if the package is absent.
adb shell pm disable-user --user 0 com.android.documentsui 2>&1 || true
# API 33 images ship the picker as the Google package: turn that off too, or the app finds a picker and asks for the folder.
adb shell pm disable-user --user 0 com.google.android.documentsui 2>&1 || true
adb shell settings put secure immersive_mode_confirmations confirmed || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
# 12-11: no system crash / "isn't responding" dialogs over the app (tablet33: "Pixel Launcher isn't responding" covered a script); emulator only
adb shell settings put global hide_error_dialogs 1 || true

# Play's way: a bundle's pieces go in together (SH1-c). -g gives every permission; a check of refusals leaves it out.
install_app() {   # install_app <folder> [-g]
    if ls "$1"/piece-*.apk >/dev/null 2>&1; then ADB_TIMEOUT=300 adb install-multiple -r ${2:-} "$1"/piece-*.apk
    else ADB_TIMEOUT=300 adb install -r ${2:-} "$1/app-debug.apk"; fi
}
install_app apk -g || { echo "INSTALL FAILED"; exit 1; }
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
    own="$(sed -n 's/^# limit: \([0-9][0-9]*\).*/\1/p' "$SCRIPT" | head -1)"   # a long walk says so itself
    timeout "${own:-${SCRIPT_TIMEOUT:-1200}}" bash -c ". '$HERE/lib.sh'; . '$SCRIPT'" || code=$?
    echo "script $NAME exit=$code after $(( $(date +%s) - START )) s"
    [ "$code" -ne 0 ] && FINAL=$code
    OUT="$OUT_BASE"; export OUT
done
code=$FINAL

ADB_TIMEOUT=60 adb logcat -d -v time > "$OUT/logcat.txt" 2>&1 || true
adb shell dumpsys battery | head -12 > "$OUT/battery.txt" 2>&1 || true
# The crash list, if any.
adb shell dumpsys dropbox --print data_app_crash 2>/dev/null | head -80 > "$OUT/crashes.txt" || true
# A freeze: where the app's own threads stood.
adb shell dumpsys dropbox --print data_app_anr 2>/dev/null | head -6000 > "$OUT/freezes.txt" || true
exit $code
