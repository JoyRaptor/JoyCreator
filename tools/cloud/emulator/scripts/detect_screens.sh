# Smart Detection's screens with three made-up moments in them, for before/after pictures (FOLD-1).
# (Sourced by run.sh.) The moments are rows written straight into the throwaway emulator's own database:
# no camera, no model. Nothing here can touch a real phone's data.
. "$HERE_LIB/lib_app.sh"

DB="/data/data/$PKG/databases/digital_forensics.db"

open_overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null; settle 6; }

through_intro
open_overlay detect
shot detect_empty
dump detect_empty

# Seed: one recording, three moments, three pictures.
make_test_png /tmp/joy_test_pic.png
adb shell am force-stop "$PKG"
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
adb shell mkdir -p "/data/data/$PKG/files/seed"
for n in 1 2 3; do
    adb push /tmp/joy_test_pic.png "/data/local/tmp/seed$n.png" >/dev/null
    adb shell cp "/data/local/tmp/seed$n.png" "/data/data/$PKG/files/seed/seed$n.png"
done
adb shell chown -R "$APPUID:$APPUID" "/data/data/$PKG/files/seed"
NOW=$(( $(date +%s) * 1000 ))
{
    echo "INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('seedm','file:///data/data/$PKG/files/seed/take.mp4','Garden take.mp4',1048576,90000,$NOW,$NOW,'LINKED');"
    n=0
    for spec in "PERSON person 0.91 12000" "VEHICLE car 0.78 33000" "PET dog 0.66 61000"; do
        n=$((n + 1))
        set -- $spec
        at=$((NOW - n * 60000))
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('seede$n','seedm','$1','$2',$4,$(($4 + 4000)),$3,1,$at,$at,$at,3,$3,0);"
        echo "INSERT OR REPLACE INTO ai_event_snapshot (snapshot_uid,event_uid,media_uid,captured_epoch_ms,timeline_ms,event_type,class_name,confidence,image_uri) VALUES ('seeds$n','seede$n','seedm',$at,$4,'$1','$2',$3,'file:///data/data/$PKG/files/seed/seed$n.png');"
    done
} > /tmp/seed.sql
adb push /tmp/seed.sql /data/local/tmp/seed.sql >/dev/null
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql" 2>&1 | tee "$OUT/seed.log"
adb shell "sqlite3 $DB 'select count(*) from ai_event_snapshot'" | tee -a "$OUT/seed.log"
adb shell chown "$APPUID:$APPUID" "$DB" "$DB-wal" "$DB-shm" 2>/dev/null

launch_app; settle 8
open_overlay detect
shot detect_gallery
dump detect_gallery

# The side menu and the two screens behind it.
tap_text "button_lab_menu"; settle 2
shot detect_menu
dump detect_menu
if tap_text "Pinboard look"; then
    settle 2; shot detect_menu_pinboard_on
    key 4; settle 2; shot detect_gallery_pinboard
    tap_text "button_lab_menu"; settle 2
    tap_text "Pinboard look"; settle 1
fi
tap_text "Activity Summary"; settle 4
shot detect_activity
key 4; settle 2
tap_text "button_lab_menu"; settle 2
tap_text "Export Center"; settle 3
shot detect_export
key 4; settle 2

# Smart Detection's settings (motion and sound), found through Settings' own search.
find_setting() {
    adb shell am force-stop "$PKG"; launch_app; settle 8
    open_overlay settings
    tap_text "Search settings"; settle 1
    adb shell input text "$1"; settle 2
    key 4; settle 1
    shot "search_$1"
}
find_setting motion
tap_text "Motion" 1 || tap_text "Motion"
settle 3
shot motion_settings; dump motion_settings
find_setting smart
tap_text "Smart Detection" 1 || tap_text "Smart Detection"
settle 3
shot detect_settings; dump detect_settings
