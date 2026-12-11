# STU-UNDO-a: the debug door's seed_test (a new TEST project with one clip) must open Studio on that project, as the
# phone-queue undo/redo check needs. Note 9 queue 36 (12-10) got the launcher with a "Complete action using: Files /
# Material Files" chooser instead. Prints VERDICT lines, the activity starts the system logged, and the front activity.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 2; key 4; settle 2
adb shell am force-stop "$PKG"; settle 2      # cold, as on the phone
adb logcat -c
NAME="TEST undo reopen (agent) 0000"
adb shell "am start -W -n $PKG/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test '$NAME'" > /tmp/start.txt 2>&1
cat /tmp/start.txt
settle 10
shot 01_after_seed_door
top=$(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity|ResumedActivity:')
echo "front: $top"
adb logcat -d -v time | grep -E "StudioTestSeed|RoomDoor|START u0|Displayed|FaditorEditor|finish|ResolverActivity|ChooserActivity|FATAL|AndroidRuntime" | head -80
if echo "$top" | grep -q FaditorEditorActivity; then say "VERDICT PASS seed_test opens Studio"; else say "VERDICT FAIL seed_test: front is: $top"; fi
key 4; settle 2
adb shell "am start -W -n $PKG/com.fadcam.ui.RoomDoorActivity -e room studio-cleanup-test --es project '$NAME'" > /dev/null 2>&1
settle 6
adb logcat -d -s StudioTestSeed | tail -3
