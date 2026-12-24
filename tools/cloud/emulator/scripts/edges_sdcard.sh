# Edge hunt 12-22: the Joy Creator folder is on an SD card, and the card is pulled out in the middle of things. Emulator only
# (it makes a virtual card with `sm`). Sourced by run.sh.
#   1 the folder can be chosen on the card, and Settings names it as a card
#   2 card out while a note is being written: the words come back with the card
#   3 card out: Library, Trash, Settings, Space, Backup, the lobby and a project open without a crash and say what is wrong
#   4 card in again: everything is listed, nothing twice, nothing gone
. "$HERE_LIB/lib_app.sh"
# A clean start whatever ran before it on this emulator: the app wiped, the crash list and rotation put back.
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }   # this app only: others fall over on a full phone
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
see() { shot "$1"; dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-18}"; }
note() { adb shell am start -n "$PKG/com.fadcam.ui.library.DocEditActivity" --es doc_path "$1" >/dev/null; settle 6; }
trap 'adb shell sm set-virtual-disk false' EXIT

adb shell sm set-virtual-disk true; settle 6
DISK=$(adb shell sm list-disks | tr -d '\r' | head -1); echo "disk: $DISK"
adb shell sm partition "$DISK" public; settle 10
adb shell sm list-volumes public | tee "$OUT/volumes.txt"
VOL=$(tr -d '\r' < "$OUT/volumes.txt" | awk '/mounted/ {print $1; exit}'); CARD=$(tr -d '\r' < "$OUT/volumes.txt" | awk '/mounted/ {print $3; exit}')
[ -n "$CARD" ] || { say "LOOK 0 no virtual card on this emulator: nothing tested"; exit 0; }
F=/storage/$CARD/JoyCreatorCard
adb shell mkdir -p "$F/Clips" || { adb root; settle 4; adb shell mkdir -p "/mnt/media_rw/$CARD/JoyCreatorCard/Clips"; }
adb shell ls -la "/storage/$CARD"

echo "######## 1: choose a folder on the card"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 8
through_intro; settle 2
tap_text "Setup" >/dev/null 2>&1; settle 4; tap_text "Joy Creator folder" >/dev/null 2>&1; settle 5
tap_text "Make my Joy Creator folder" >/dev/null 2>&1; settle 8
tap_text "Show roots" >/dev/null 2>&1; settle 3; see roots
tap_text "Virtual" >/dev/null 2>&1 || tap_text "SD card" >/dev/null 2>&1 || tap_text "$CARD" >/dev/null 2>&1; settle 4
tap_text "JoyCreatorCard" >/dev/null 2>&1; settle 3; see card_picker
tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "USE THIS FOLDER" >/dev/null 2>&1; settle 3
tap_text "=ALLOW" >/dev/null 2>&1; settle 6; tap_text "Start creating" >/dev/null 2>&1; settle 4
overlay settings; see card_settings
grep -q "JoyCreatorCard" "$OUT/ui_card_settings.xml" && say "PASS 1 the folder is on the card" || { say "FAIL 1 the folder on the card was not chosen"; cat "$RES"; echo "script done"; false; }
if grep -q "JoyCreatorCard" "$OUT/ui_card_settings.xml"; then
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=8" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb push /tmp/s.mp4 "$F/Clips/TEST_card.mp4" >/dev/null
adb shell "printf 'first line\n' > $F/TEST_card.md"
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio --es seed_test "TEST card project" >/dev/null; settle 12; key 3; settle 8
launch_app; settle 8; overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 3; see card_library 40
adb shell ls -R "$F" > "$OUT/files_before.txt"

echo "######## 2: the card goes while a note is written"
note TEST_card.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1; adb shell input text "one"; settle 5
C0=$(crashes); adb shell sm unmount "$VOL"; settle 2
adb shell input text "two"; settle 2; see note_card_out; key 4; settle 1; key 4; settle 4

echo "######## 3: every screen with the card out"
launch_app; settle 8; see out_lobby 30
for o in library trash settings; do overlay $o 8; see "out_$o" 26; key 4; settle 2; done
for a in SpaceActivity BackupActivity JoyFolderSetupActivity; do adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.$a" >/dev/null; settle 6; see "out_$a" 18; key 4; settle 2; done
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio >/dev/null; settle 10; see out_studio 14; key 3; settle 4
[ "$(crashes)" = "$C0" ] && say "PASS 3 no crash with the card out" || { say "FAIL 3 the app closed with the card out"; adb logcat -d -b crash | tail -40 > "$OUT/crash_out.txt"; }

echo "######## 4: the card is back"
adb shell sm mount "$VOL"; settle 8; adb shell am force-stop "$PKG"; launch_app; settle 10
note TEST_card.md; settle 5; see note_card_back; key 4; settle 1; key 4; settle 5
echo "the note: [$(adb shell cat "$F/TEST_card.md" | tr -d '\r')]"
adb shell grep -q two "$F/TEST_card.md" && say "PASS 2 the words typed with the card out are in the note" || say "FAIL 2 the words typed with the card out are gone"
overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 3; see back_library 40
adb shell ls -R "$F" > "$OUT/files_after.txt"; diff "$OUT/files_before.txt" "$OUT/files_after.txt"
missing=$(comm -23 <(sort -u "$OUT/files_before.txt") <(sort -u "$OUT/files_after.txt") | grep -v '^$' | grep -vc "index")
[ "$missing" = 0 ] && say "PASS 4 every file is there again" || say "FAIL 4 $missing files are missing after the card came back"
[ "$(grep -c 'TEST card project.joyproject\|TEST card project' "$OUT/files_after.txt")" -le "$(grep -c 'TEST card project' "$OUT/files_before.txt")" ] && say "PASS 4 the project is there once" || say "LOOK 4 the project is there more than before"
fi
adb logcat -d -b crash > "$OUT/crash-buffer.txt"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
