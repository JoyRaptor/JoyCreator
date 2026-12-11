# FLD-d's Note 9 look needs Detect moments on a phone that has none, and a phone's adb cannot write Detect's database.
# The debug door's detect-seed-test puts three TEST moments in from inside the app; detect-cleanup-test takes them and
# their cards on Detect's board away again. This checks both, and the pin path a phone-queue entry then walks:
# hold a card, the batch button, Select all, the batch button, Pin to Story Board, then Detect's Story Board door.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
PASS=0; FAIL=0
ok() { echo "PASS $1"; PASS=$((PASS + 1)); }
bad() { echo "FAIL $1"; FAIL=$((FAIL + 1)); }
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
DB="/data/data/$PKG/databases/digital_forensics.db"
q() { adb shell "sqlite3 $DB \"$1\"" 2>/dev/null | tr -d '\r'; }
dump_count() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | tr -d '\r'; }
board_json() { for b in $(adb shell ls "$F/.joycreator/boards" 2>/dev/null | tr -d '\r' | grep 'board.json'); do
    t=$(adb shell cat "$F/.joycreator/boards/$b" | tr -d '\r'); echo "$t" | grep -q '"detect":true' && echo "$t"; done; }

# Detect makes its database the first time it is opened
adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle 8
adb logcat -c
adb shell am start -W -n "$DOOR" -e room detect-seed-test >/dev/null; settle 4
adb logcat -d -s DetectTestSeed | tail -2
adb logcat -d -s DetectTestSeed | grep -q "seeded 3 TEST moments" && ok "the door seeded 3 TEST moments" || bad "no 'seeded 3' in the log"
[ "$(q "select count(*) from ai_event_snapshot where snapshot_uid like 'jctest-%'")" = "3" ] && ok "Detect's database holds 3 TEST snapshots" \
    || bad "Detect's database: $(q "select count(*) from ai_event_snapshot")"

adb shell am start -W -n "$DOOR" -e room detect >/dev/null; settle 6
shot detect_seeded
N=$(dump_count "image_gallery_snapshot")
[ "${N:-0}" -ge 3 ] && ok "Detect shows the 3 TEST snapshots ($N cards)" || bad "Detect shows $N snapshot cards"

XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "image_gallery_snapshot")
if [ -n "$XY" ]; then set -- $XY; adb shell input swipe $1 $2 $1 $2 1300; fi
settle 2
tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3
if tap_text "Select all" >/dev/null 2>&1; then settle 2; tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3; fi
shot detect_batch_sheet
adb logcat -c
tap_text "Pin to Story Board" >/dev/null 2>&1; settle 5
adb logcat -d -s StoryBoard:I | grep -q "detect pinned 3 of 3" && ok "all three pinned through the batch sheet" || bad "pin: $(adb logcat -d -s StoryBoard:I | tail -1)"
J=$(board_json)
echo "$J" | grep -q '"snapshot":"jctest-s1"' && ok "Detect's board holds the TEST cards" || bad "Detect's board: $J"

adb logcat -c
tap_text "Detect's Story Board" >/dev/null 2>&1; settle 7
shot detect_board
adb logcat -d -s StoryBoard:I | grep -q "Detect, 3 cards" && ok "Detect's door opens its board with 3 cards" || bad "board: $(adb logcat -d -s StoryBoard:I | tail -1)"
key 4; settle 2

adb logcat -c
adb shell am start -W -n "$DOOR" -e room detect-cleanup-test >/dev/null; settle 4
adb logcat -d -s DetectTestSeed | tail -2
adb logcat -d -s DetectTestSeed | grep -q "cleaned: 3 cards" && ok "cleanup took the 3 cards off" || bad "cleanup: $(adb logcat -d -s DetectTestSeed | tail -1)"
[ "$(q "select count(*) from ai_event_snapshot where snapshot_uid like 'jctest-%'")" = "0" ] \
    && [ "$(q "select count(*) from ai_event where event_uid like 'jctest-%'")" = "0" ] \
    && [ "$(q "select count(*) from media_asset where media_uid like 'jctest-%'")" = "0" ] && ok "no TEST rows left in Detect's database" || bad "TEST rows left"
board_json | grep -q 'jctest-' && bad "a TEST card is still on Detect's board" || ok "no TEST card left on Detect's board"
[ -z "$(adb shell ls "/data/data/$PKG/files/detect-test" 2>/dev/null | tr -d '\r')" ] && ok "the TEST pictures are gone" || bad "TEST pictures left"

# the phone's way when its screen cannot be read: the door pins them with the batch sheet's own call
adb logcat -c
adb shell am start -W -n "$DOOR" -e room detect-seed-test >/dev/null; settle 3
adb shell am start -W -n "$DOOR" -e room detect-pin-test >/dev/null; settle 4
adb logcat -d -s DetectTestSeed | grep -q "pinned 3 of 3" && ok "the door pinned 3 of 3" || bad "door pin: $(adb logcat -d -s DetectTestSeed | tail -1)"
board_json | grep -q '"tags":\["person"\]' && ok "door-pinned cards carry Detect's labels as tags" || bad "door pin tags: $(board_json)"
adb shell am start -W -n "$DOOR" -e room detect-cleanup-test >/dev/null; settle 4
board_json | grep -q 'jctest-' && bad "door-pinned TEST cards left" || ok "door-pinned TEST cards cleaned"
echo "detect_seed_door: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
