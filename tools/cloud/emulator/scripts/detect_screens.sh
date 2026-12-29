# Smart Detection's screens with three made-up moments in them, for before/after pictures (FOLD-1).
# (Sourced by run.sh.) The moments are rows written straight into the throwaway emulator's own database:
# no camera, no model. Nothing here can touch a real phone's data.
. "$HERE_LIB/lib_app.sh"
start_clean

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
    # Sixty more without a picture, over four days: the activity summary has a day to show, the gallery stays as it is.
    for i in $(seq 1 60); do
        set -- $(case $((i % 5)) in 0|1|2) echo "PERSON person";; 3) echo "VEHICLE car";; *) echo "PET dog";; esac)
        at=$((NOW - (i * i * 97 % 5700) * 60000))
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,bbox_norm,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('seedx$i','seedm','$1','$2',1000,2000,0.$((50 + i * 7 % 45)),'0.$((10 + i * 13 % 80)),0.$((40 + i * 5 % 50)),0.2,0.3',1,$at,$at,$at,1,0.$((50 + i * 7 % 45)),0);"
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
tap_text "Pinboard look"; settle 2; shot detect_menu_pinboard_on
key 4; settle 2; shot detect_gallery_pinboard
tap_text "button_lab_menu"; settle 2; tap_text "Only pictures"; tap_text "=3"; settle 2
key 4; settle 2; shot detect_gallery_pictures
tap_text "button_lab_menu"; settle 2; tap_text "=Cards"; settle 1
key 4; settle 2; shot detect_gallery_three
tap_text "button_lab_menu"; settle 2; tap_text "=2"; settle 1; key 4; settle 2
hold_text "text_gallery_title"; settle 2; shot detect_gallery_chosen; dump detect_gallery_chosen
key 4; settle 2
tap_text "button_lab_menu"; settle 2
tap_text "Activity Summary"; settle 4
shot detect_activity
dump detect_activity
if tap_text "Everything"; then
    settle 3; shot detect_activity_all
    adb shell input swipe 200 700 900 700 1500; settle 2; shot detect_activity_slid; dump detect_activity_slid
    tap_text "=Pet (1)"; settle 2; swipe 540 1900 540 900; settle 2; shot detect_activity_pet
fi
key 4; settle 2
tap_text "button_lab_menu"; settle 2
tap_text "Export pictures" || tap_text "Export Center"; settle 3
shot detect_export
dump detect_export
# Really saved, and the file opened again (FR1-d7): on a phone whose file picker is off (as here), and with one.
read_export() {
    Z=$(adb shell 'ls -t /sdcard/Download/Detect*.zip' 2>/dev/null | tr -d '\r' | head -1)
    if [ -z "$Z" ] || ! adb pull "$Z" "$OUT/detect_export_$1.zip" >/dev/null; then
        echo "EXPORT $1 FAIL no file" | tee -a "$OUT/detect_export.txt"
        return
    fi
    python3 - "$OUT/detect_export_$1.zip" "$1" <<'PY' | tee -a "$OUT/detect_export.txt"
import json, sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
rows = json.loads(z.read("manifest.json"))["snapshots"]
bad = z.testzip() or [r["snapshot_uid"] for r in rows if not r["file"] or not z.getinfo(r["file"]).file_size]
seen = {"seeds1", "seeds2", "seeds3"} <= {r["snapshot_uid"] for r in rows}
print("EXPORT", sys.argv[2], "PASS" if seen and not bad else "FAIL", len(rows), "moments,", len(z.namelist()) - 1, "pictures", bad or "")
PY
    adb shell "rm '$Z'"
}
if tap_text "detect_export_save"; then
    settle 6; shot detect_export_saved; dump detect_export_saved
    read_export no-picker
    adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1
    settle 10
    tap_text "detect_export_save"; settle 5; shot detect_export_where
    tap_text "button1" || tap_text "SAVE" || tap_text "Save"
    settle 6; shot detect_export_chosen
    read_export picker
    adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1; adb shell pm disable-user --user 0 com.google.android.documentsui >/dev/null 2>&1
fi
key 4; settle 2

# A picture opened, and what is known of it (FR1-d5).
adb shell am force-stop "$PKG"; settle 1; launch_app; settle 8; open_overlay detect      # with a picker the app asked for its folder
tap_text "text_gallery_title"; settle 4
tap_text "look_details" || tap_text "imageViewerMore"; settle 3
shot detect_info; dump detect_info
tap_text "Copy all this" && { settle 2; shot detect_info_copied; }
key 4; settle 2; key 4; settle 2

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
