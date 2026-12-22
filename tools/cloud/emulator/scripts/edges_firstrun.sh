# Edge hunt 12-22: a new person who presses Back at every step, says No to everything, and turns the phone. A shot of each
# step; FAIL only for a crash, a dead end or a step that swallows Back. Emulator only (it wipes the app). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
# A clean start whatever ran before it on this emulator: the app wiped, the crash list and rotation put back.
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
# run.sh installs with every permission granted; a new person has granted none.
for q in CAMERA RECORD_AUDIO READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION READ_PHONE_STATE; do
    adb shell pm revoke "$PKG" "android.permission.$q" >/dev/null 2>&1
done
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }   # this app only: others fall over on a full phone
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.]+' | tr -d '\r'; }
see() { shot "$1"; dump "$1"; echo "-- $1  front: $(front)"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-14}"; }
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
turn() { adb shell settings put system user_rotation "$1"; settle 3; }
trap 'adb shell settings put system user_rotation 0' EXIT

adb shell mkdir -p "$F"; adb shell settings put system accelerometer_rotation 0
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10

echo "######## 1: Back at every step of the first run"
launch_app; settle 9; see fr_1
key 4; settle 3; see fr_back_1; launch_app; settle 6; see fr_again
tap_text "Start creating" >/dev/null 2>&1; settle 4; see fr_2
key 4; settle 3; see fr_back_2; launch_app; settle 4
tap_text "Start creating" >/dev/null 2>&1; settle 3; turn 1; see fr_2_side; turn 0
tap_text "Let me in" >/dev/null 2>&1; settle 8; see fr_3
tap_text "Got it" >/dev/null 2>&1; settle 1; key 4; settle 3; see fr_back_3; launch_app; settle 8; see fr_lobby 30

echo "######## 2: the folder step, then the picker, Back out of both"
tap_text "Setup" >/dev/null 2>&1; settle 4; tap_text "Joy Creator folder" >/dev/null 2>&1; settle 5; see folder_step
tap_text "Make my Joy Creator folder" >/dev/null 2>&1; settle 7; see folder_picker; key 4; settle 2; key 4; settle 2; key 4; settle 3; see folder_cancelled
case "$(front)" in *documentsui*) say "LOOK 2 still in the picker" ;; esac
launch_app; settle 6; see lobby_after_cancel 20

echo "######## 3: every room of mine with no folder chosen"
for o in library trash settings; do overlay $o; see "nofolder_$o" 24; turn 1; shot "nofolder_${o}_side"; turn 0; key 4; settle 2; done
for a in SpaceActivity BackupActivity; do adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.$a" >/dev/null; settle 5; see "nofolder_$a" 20; key 4; settle 2; done

echo "######## 4: No to every permission"
C0=$(crashes)
for n in 1 2 3; do
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room capture >/dev/null; settle 7; see "refuse_${n}_a" 20
    for k in 1 2 3 4 5; do
        front | grep -q permission || break
        tap_text "Deny & don" >/dev/null 2>&1 || tap_text "=Deny" >/dev/null 2>&1 || tap_text "Deny" >/dev/null 2>&1 || tap_text "Don" >/dev/null 2>&1; settle 3
    done
    see "refuse_${n}_b" 24; key 4; settle 2; adb shell am force-stop "$PKG"; settle 1
done
[ "$(crashes)" = "$C0" ] && say "PASS 4 refusing every permission does not close the app" || say "FAIL 4 the app closed after a refused permission"

echo "######## 5: turning the phone with things open"
launch_app; settle 8; choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=8" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb shell mkdir -p "$F/Clips"; adb push /tmp/s.mp4 "$F/Clips/TEST_turn.mp4" >/dev/null
overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 2; see turn_library 20; turn 1; see turn_library_side 20; turn 0
hold_text "TEST_turn" 1200; settle 3; see turn_sheet; turn 1; see turn_sheet_side; turn 0; see turn_sheet_back; key 4; settle 2
hold_text "TEST_turn" 1200; settle 3; tap_text "Rename" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Rename" >/dev/null 2>&1; }; settle 2
adb shell input text "xyz"; settle 1; see turn_rename; turn 1; see turn_rename_side; turn 0; see turn_rename_back; key 4; settle 1; key 4; settle 2
overlay library 5; tap_text "TEST_turn" >/dev/null 2>&1; settle 2; turn 1; see turn_player_side; turn 0; see turn_player_back; key 4; settle 2
front | grep -q "$PKG" && say "PASS 5 still in the app after every turn" || say "FAIL 5 left the app"
[ "$(crashes)" = "$C0" ] && say "PASS 5 no crash on any turn" || say "FAIL 5 a crash on a turn"

adb logcat -d -b crash > "$OUT/crash-buffer.txt"
[ "$(crashes)" = 0 ] && say "PASS no crash in the whole walk" || say "FAIL $(crashes) crashes in the walk"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
