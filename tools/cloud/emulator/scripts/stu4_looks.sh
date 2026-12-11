# STU-4b / STU-4d exploration + proof on the emulator: the debug door makes TEST projects (seed_kind sprite / puppet,sound)
# and the UI is driven the way the Note 9 queue script will drive it. Every step photographs and lists the screen.
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
look() { shot "$1"; dump "$1"; echo "--- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
through_intro; settle 4
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb logcat -c
# ---- STU-4d: a sprite with a warp net
N4D="TEST stu4d sprite (agent) $(date +%H%M)"
adb shell am start -W -n "$DOOR" -e room studio --es seed_test "$N4D" --es seed_kind sprite >/dev/null; settle 10
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
look sprite_open
tap 540 900; settle 3
look sprite_selected 60
tap_text "=Bend" >/dev/null 2>&1; settle 3
look bend_on 60
swipe 540 900 340 1200 800; settle 3
look bend_after_move 60
swipe 540 1250 640 1350 800; settle 3
look bend_after_corner 30
key KEYCODE_BACK; settle 2
adb shell am start -W -n "$DOOR" -e room studio-cleanup-test --es project "$N4D" >/dev/null; settle 4
# ---- STU-4b: puppet + sound
N4B="TEST stu4b puppet (agent) $(date +%H%M)"
adb shell am start -W -n "$DOOR" -e room studio --es seed_test "$N4B" --es seed_kind puppet,sound >/dev/null; settle 10
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
look pup_open 60
hold 540 900 1100; settle 3
look pup_held 60
adb logcat -d -s StudioTestSeed PuppetFinger > "$OUT/seed.log"
adb shell am start -W -n "$DOOR" -e room studio-cleanup-test --es project "$N4B" >/dev/null; settle 4
echo done
