# STU-3 + FOLD-1 marks, second half: loud moments and Detect moments become marks, and a looped region really loops.
# The demo project's first card is replaced by a made video with two loud bursts (the emulator cannot import a video:
# FFmpegKit has no x86_64 build). Detect rows are seeded for that clip: this proves the marks path, not the detector.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
box() { grep -o 'resource-id="[^"]*editor_timeline_view"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' /tmp/ui.xml | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' '; }
open_marks() {
    dump; read -r tl tt tr tb <<<"$(box)"
    hold "$(( (tl + tr) / 2 ))" "$((tt + 24))" 900; settle 3
    dump popup; grep -q "Marks &amp; regions" /tmp/ui.xml || { tap_text " mark"; settle 3; }
}
close_marks() { tap_text "Close bookmarks and regions" >/dev/null 2>&1 || key KEYCODE_BACK; settle 2; }
editor() { adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=640x360:rate=30:duration=6" \
  -f lavfi -i "aevalsrc='0.01*sin(2*PI*300*t)+0.8*sin(2*PI*900*t)*(between(t,0.8,1.2)+between(t,3.4,3.8))':d=6:s=44100" \
  -c:v libx264 -profile:v baseline -pix_fmt yuv420p -c:a aac -shortest /tmp/loud.mp4 || echo "ffmpeg failed"

through_intro
settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
adb shell am force-stop "$PKG"; settle 2
A="files/faditor/projects/$PID/assets"
adb push /tmp/loud.mp4 /data/local/tmp/loud.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/loud.mp4
adb shell "run-as $PKG cp /data/local/tmp/loud.mp4 $A/demo_card1.mp4" && echo "card 1 replaced"
adb shell "run-as $PKG ls -l $A"
adb shell "run-as $PKG sh -c 'rm -rf cache/*'" >/dev/null 2>&1
editor; shot opened

echo "######## loud moments"
open_marks; tap_text "Loud moments"; settle 3; shot loud_3s; settle 6; shot loud_9s; list loud 30
tap_text "Add marks"; settle 4; shot loud_added; list loud_added 30
close_marks

echo "######## Detect moments (rows seeded for this clip)"
DB="/data/data/$PKG/databases/digital_forensics.db"
if ! adb shell "ls $DB" >/dev/null 2>&1; then
    adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle 8
    editor
fi
NOW=$(( $(date +%s) * 1000 ))
i=0
: > /tmp/seed.sql
for u in "project://assets/demo_card1.mp4" "file:///data/user/0/$PKG/$A/demo_card1.mp4" "file:///data/data/$PKG/$A/demo_card1.mp4" "/data/user/0/$PKG/$A/demo_card1.mp4"; do
    i=$((i+1))
    echo "INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('mm$i','$u','demo',1000,6000,$NOW,$NOW,'LINKED');" >> /tmp/seed.sql
    n=0
    for spec in "PERSON person 0.91 2000" "PET dog 0.70 4200"; do
        n=$((n+1)); set -- $spec
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('me$i$n','mm$i','$1','$2',$4,$(($4+500)),$3,1,$NOW,$NOW,$NOW,3,$3,0);" >> /tmp/seed.sql
    done
done
adb push /tmp/seed.sql /data/local/tmp/seed.sql >/dev/null
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql" && echo seeded
open_marks; tap_text "Detect found"; settle 3; shot detect_3s; settle 6; shot detect_9s; list detect 30
tap_text "Add marks"; settle 4; shot detect_added; list detect_added 30
close_marks
tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo"; settle 3; shot detect_undone

echo "######## playback without a loop (control), then a looped region"
editor
play() { tap_text "btn_play" >/dev/null 2>&1 || tap_text "Play"; }
dump; read -r tl tt tr tb <<<"$(box)"
play; for i in 1 2 3 4 5; do sleep 2; shot "noloop_$i"; done
adb shell am force-stop "$PKG"; settle 2; editor
open_marks; tap_text "=Set In" || tap_text "Set In"; settle 2; close_marks
dump; read -r tl tt tr tb <<<"$(box)"
swipe "$((tr * 3 / 4))" "$((tb - 30))" "$((tr / 3))" "$((tb - 30))" 800; settle 4
tap_text "End region here" || echo "NO End region here chip"; settle 3; shot region
open_marks; tap_text "=Regions" >/dev/null 2>&1; settle 2; tap_text "Make this the active loop region" >/dev/null 2>&1; settle 1; tap_text "Loop off"; settle 2; shot loop_on; close_marks
play; for i in 1 2 3 4 5 6 7 8; do sleep 2; shot "loop_$i"; done
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
