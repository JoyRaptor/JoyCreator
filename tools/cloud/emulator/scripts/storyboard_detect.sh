# FLD-d second pass (owner's picks B2 E2 I3 J2 G2): Detect's snapshots onto Detect's own Story Board, and back out to
# Studio as one recording with a mark at each moment. Three made-up moments are written straight into the throwaway
# emulator's Detect database (no camera, no model), pointing at a real 6 s test video. Logs: tag StoryBoard.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb shell "rm -f $F/.joycreator/boards/*"   # none left by a walk before this one on the same emulator
dump_has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv "^0$"; }
board_files() { adb shell ls "$F/.joycreator/boards" | tr -d '\r' | grep 'board.json'; }
resumed() { adb shell dumpsys activity activities | grep -m1 mResumedActivity; }
open_overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null; settle 6; }

# Detect makes its database the first time it is opened
open_overlay detect; settle 4
# Seed: one recording, three moments, three pictures
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=640x360:rate=30:duration=6" -c:v libx264 -profile:v baseline \
    -pix_fmt yuv420p /tmp/take.mp4 || echo "ffmpeg failed"
make_test_png /tmp/joy_test_pic.png
DB="/data/data/$PKG/databases/digital_forensics.db"
adb shell am force-stop "$PKG"
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
adb shell mkdir -p "/data/data/$PKG/files/seed"
adb push /tmp/take.mp4 /data/local/tmp/take.mp4 >/dev/null
adb shell cp /data/local/tmp/take.mp4 "/data/data/$PKG/files/seed/take.mp4"
for n in 1 2 3; do
    adb push /tmp/joy_test_pic.png "/data/local/tmp/seed$n.png" >/dev/null
    adb shell cp "/data/local/tmp/seed$n.png" "/data/data/$PKG/files/seed/seed$n.png"
done
adb shell chown -R "$APPUID:$APPUID" "/data/data/$PKG/files/seed"
NOW=$(( $(date +%s) * 1000 ))
{
    echo "INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('seedm','file:///data/data/$PKG/files/seed/take.mp4','Garden take.mp4',1048576,6000,$NOW,$NOW,'LINKED');"
    n=0
    for spec in "PERSON person 0.91 1000" "VEHICLE car 0.78 2500" "PET dog 0.66 4000"; do
        n=$((n + 1))
        set -- $spec
        at=$((NOW - n * 60000))
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('seede$n','seedm','$1','$2',$4,$(($4 + 500)),$3,1,$at,$at,$at,3,$3,0);"
        echo "INSERT OR REPLACE INTO ai_event_snapshot (snapshot_uid,event_uid,media_uid,captured_epoch_ms,timeline_ms,event_type,class_name,confidence,image_uri) VALUES ('seeds$n','seede$n','seedm',$at,$4,'$1','$2',$3,'file:///data/data/$PKG/files/seed/seed$n.png');"
    done
} > /tmp/seed.sql
adb push /tmp/seed.sql /data/local/tmp/seed.sql >/dev/null
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql" 2>&1 | head -3
adb shell "sqlite3 $DB 'select count(*) from ai_event_snapshot'"
adb shell chown "$APPUID:$APPUID" "$DB" "$DB-wal" "$DB-shm" 2>/dev/null

launch_app; settle 8
open_overlay detect
shot detect_gallery
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
if dump_has "Detect's Story Board"; then echo "CHECK Detect has a Story Board door: PASS"; else echo "CHECK Detect has a Story Board door: FAIL"; fi

# choose all three: hold one card (selection mode), then the batch sheet's Select all, then the batch sheet again
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "image_gallery_snapshot")
echo "first card at $XY"
if [ -n "$XY" ]; then set -- $XY; adb shell input swipe $1 $2 $1 $2 1300; fi
settle 2; shot detect_selecting
tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3
shot detect_batch_sheet
if tap_text "Select all" >/dev/null 2>&1; then settle 2; tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3; fi
shot detect_batch_sheet2
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
adb logcat -c
tap_text "Pin to Story Board" >/dev/null 2>&1; settle 5
shot detect_pinned
adb logcat -d -s StoryBoard:I | tail -3
if adb logcat -d -s StoryBoard:I | grep -q "detect pinned 3 of 3"; then echo "CHECK all three snapshots pinned: PASS"; else echo "CHECK all three snapshots pinned: FAIL"; fi
if dump_has "pinned to Detect's board"; then echo "CHECK the bar says where they went: PASS"; else echo "CHECK the bar says where they went: LOOK (detect_pinned.png)"; fi

echo "--- boards"; board_files
J=""
for b in $(board_files); do
    t=$(adb shell cat "$F/.joycreator/boards/$b" | tr -d '\r')
    if echo "$t" | grep -q '"detect":true'; then J="$t"; fi
done
echo "$J"
if [ -n "$J" ]; then echo "CHECK Detect's own board made: PASS"; else echo "CHECK Detect's own board made: FAIL"; fi
if echo "$J" | grep -q '"snapshot":"seeds1"' && echo "$J" | grep -q '"snapshot":"seeds3"'; then echo "CHECK board holds the snapshots: PASS"; else echo "CHECK board holds the snapshots: FAIL"; fi
if echo "$J" | grep -q '"tags":\["person"\]' && echo "$J" | grep -q '"tags":\["dog"\]'; then echo "CHECK Detect's labels became tags: PASS"; else echo "CHECK Detect's labels became tags: FAIL"; fi

# the door opens Detect's board
adb logcat -c
open_overlay detect
tap_text "Detect's Story Board" >/dev/null 2>&1; settle 7
adb logcat -d -s StoryBoard:I | tail -2
if resumed | grep -q StoryBoardActivity; then echo "CHECK Detect's door opens the board screen: PASS"; else echo "CHECK Detect's door opens the board screen: FAIL"; resumed; fi
if adb logcat -d -s StoryBoard:I | grep -q "Detect, 3 cards"; then echo "CHECK it shows Detect's board with 3 cards: PASS"; else echo "CHECK it shows Detect's board with 3 cards: FAIL"; fi
shot detect_board
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
if dump_has "Person 0:01"; then echo "CHECK a snapshot card is named by what Detect found and when: PASS"; else echo "CHECK a snapshot card is named by what Detect found and when: FAIL"; fi
if dump_has "#person"; then echo "CHECK tag chips show Detect's labels: PASS"; else echo "CHECK tag chips show Detect's labels: FAIL"; fi

# Send: one recording, three marks
adb logcat -c
tap_text "Send to Studio" >/dev/null 2>&1; settle 14
adb logcat -d -s StoryBoard:I | tail -2
if adb logcat -d -s StoryBoard:I | grep -q "send 1 files, 3 marks, left out 0 (1 recordings from Detect)"; then echo "CHECK Send hands the recording and 3 moments to Studio: PASS"; else echo "CHECK Send hands the recording and 3 moments to Studio: FAIL"; fi
if resumed | grep -q FaditorEditorActivity; then echo "CHECK Studio opens: PASS"; else echo "CHECK Studio opens: FAIL"; resumed; fi
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_from_detect
if dump_has "3 marks"; then echo "CHECK Studio holds the 3 moments as marks: PASS"; else echo "CHECK Studio holds the 3 moments as marks: LOOK (studio_from_detect.png)"; fi

# The film goes away (deleted, moved out of the app): its moments are left out and the person is told, Studio does not open on nothing
key 3; settle 2
adb shell am force-stop "$PKG"; launch_app; settle 9
open_overlay detect
tap_text "Detect's Story Board" >/dev/null 2>&1; settle 7
adb shell rm -f "/data/data/$PKG/files/seed/take.mp4"     # while the board is open
adb logcat -c
tap_text "Send to Studio" >/dev/null 2>&1; settle 2
shot film_gone
settle 8
if resumed | grep -q FaditorEditorActivity; then echo "CHECK a moment whose film has gone does not open an empty Studio: FAIL"; else echo "CHECK a moment whose film has gone does not open an empty Studio: PASS"; fi
adb logcat -d -s StoryBoard:I | tail -2
echo "script done"
