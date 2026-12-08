# FILE-1's two "real use only" checks, on a throwaway emulator: (A) the "make a Recordings folder?" offer when 20+
# recordings lie loose among more other files; (B) recording when the Joy Creator folder has gone: the take is kept inside
# the app, with a notice. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
setup_screen() { adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.JoyFolderSetupActivity" >/dev/null; settle 10; }

adb shell mkdir -p $F
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

echo "######## A: 22 loose recordings among 30 other files"
adb shell "cd $F && i=10; while [ \$i -lt 32 ]; do echo x > \"Camera 2026-12-01 10.\$i.mp4\"; i=\$((i+1)); done; i=10; while [ \$i -lt 40 ]; do echo x > \"drawing notes \$i.txt\"; i=\$((i+1)); done; ls | wc -l"
adb shell am force-stop "$PKG"; settle 2
setup_screen; shot offer; list offer
swipe 540 1700 540 700 400; settle 2; shot offer_lower
if tap_text "Make Recordings folder"; then
    settle 12; shot offer_done; list offer_done
else
    echo "NO OFFER on the folder screen"
fi
echo "== top of the folder after:"; adb shell "ls -p $F | grep -c -v / ; ls -p $F | grep /; ls $F/Recordings 2>/dev/null | wc -l"

echo "######## B: the folder is gone when recording starts"
adb shell am force-stop "$PKG"; settle 2
adb shell mv $F /sdcard/Documents/JoyCreatorMoved
adb shell "find /sdcard/ /data/data/$PKG/ -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort > /tmp/before.txt
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null; settle 10
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot capture_no_folder
tap_text "buttonStartStop" || echo "NO start button"
settle 3; shot recording_started; list recording_started 40
settle 10; tap_text "buttonStartStop" || echo "NO stop button"
settle 12; shot recording_stopped
adb shell "find /sdcard/ /data/data/$PKG/ -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort > /tmp/after.txt
echo "== new recordings:"; comm -13 /tmp/before.txt /tmp/after.txt
adb logcat -d | grep -i -E "effectiveStorageMode|keeping|inside the app|unreachable|joy.?folder" | head -15
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
