# SH1-a: the Play build (play flavour, release, R8 minified, Play manifest) opened in every wing from a fresh install.
# Run with:  tools/cloud-build.ps1 emulator <ref> sh1a_play_smoke phone "" playRelease
# A wing passes when the app is still running a few seconds after it opened, no crash or freeze was logged for the
# app since the last wing, and the app kept no crash report (CRASH-1) of its own. One picture per wing. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
alive() { [ -n "$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')" ]; }
crash_lines() { { adb logcat -d -b crash 2>/dev/null; adb logcat -d 2>/dev/null | grep -E "ANR in $PKG|Fatal signal .*$PKG|FATAL EXCEPTION"; } | grep -c .; }
report_kept() { adb shell "ls /data/data/$PKG/files/crash/pending.txt" 2>/dev/null | grep -q pending.txt; }
dismiss() { local g; for g in "Got it" "Not now" "Skip" "Close" "Maybe later"; do tap_text "=$g" >/dev/null 2>&1 && settle 2; done; }

say "INFO package $PKG"
adb shell dumpsys package "$PKG" | grep -m1 versionName | sed 's/^ */INFO /' | tee -a "$RES"
if adb shell dumpsys package "$PKG" | grep -q "android.permission.MANAGE_EXTERNAL_STORAGE"; then
    say "FAIL the Play build asks for all-files access (MANAGE_EXTERNAL_STORAGE)"
else
    say "PASS the Play build does not ask for all-files access"
fi
case "$PKG" in *.beta) say "FAIL this is the debug app ($PKG), not the Play build";; *) say "PASS a non-debug package ($PKG)";; esac
adb shell dumpsys package "$PKG" | grep -q "pkgFlags=.*DEBUGGABLE" && say "FAIL the build is debuggable" || say "PASS the build is not debuggable"

adb logcat -c; adb logcat -b crash -c 2>/dev/null
BASE=0
wing() {   # wing <name>  (after the wing's screen was asked for)
    local name="$1"
    settle 12
    dismiss
    settle 3
    shot "wing_$name"
    local now; now=$(crash_lines)
    local top; top=$(adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | sed 's/.*{//; s/}.*//')
    if ! alive; then say "FAIL $name: the app is not running (top: $top)"
    elif [ "$now" -gt "$BASE" ]; then say "FAIL $name: a crash or freeze was logged"; adb logcat -d -b crash | tail -40 > "$OUT/crash_$name.txt"
    elif report_kept; then say "FAIL $name: the app kept a crash report"
    else say "PASS $name opened and kept running ($top)"; fi
    BASE=$now
}
start() { adb shell am start -n "$PKG/$1" "${@:2}" > /dev/null 2>&1; }

through_intro
wing lobby

lobby() { adb shell am force-stop "$PKG"; settle 2; launch_app; settle 10; dismiss; }
# Studio, the user's way: the lobby's Start one > Blank audio project
lobby
tap_text "=Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1
wing studio
adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | grep -q FaditorEditorActivity \
    && say "PASS studio: the editor is the screen in front" || say "FAIL studio: the editor did not open"
key 4; settle 3; key 3; settle 2
# Capture and Sprite Lab, from the lobby's headers
lobby; tap_text "=CAPTURE" >/dev/null 2>&1; wing capture_lobby; key 3; settle 2
lobby; tap_text "=SPRITE LAB" >/dev/null 2>&1; wing spritelab_lobby; key 3; settle 2

start cc.joycreator.joybrush.android.JoyBrushActivity;               wing joybrush;  key 3; settle 2
start cc.joycreator.avatar.AvatarRoomActivity;                       wing avatar;    key 3; settle 2
start com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;        wing spritelab_no_project; key 3; settle 2
start com.fadcam.vislab.room.VisLabActivity --ez vislab_still true;  wing vislab;    key 3; settle 2
start cc.joycreator.textlab.TextLabActivity;                         wing textlab;   key 3; settle 2
start com.fadcam.MainActivity --es open_overlay library;             wing library;   key 3; settle 2
start com.fadcam.ui.faditor.ai.ChatAssistantActivity;                wing joybot;    key 3; settle 2
start cc.joycreator.joybrush.android.quicksketch.QuickSketchActivity; wing quicksketch; key 3; settle 2

adb logcat -d -b crash > "$OUT/crash-buffer.txt" 2>&1
adb logcat -d -s AndroidRuntime:E > "$OUT/androidruntime.txt" 2>&1
grep -c '^PASS' "$RES" | sed 's/^/INFO passed: /' | tee -a "$RES"
grep -c '^FAIL' "$RES" | sed 's/^/INFO failed: /' | tee -a "$RES"
echo "script done"
