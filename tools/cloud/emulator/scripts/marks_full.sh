# STU-3 + FOLD-1 marks: a made test video (30 s, three loud bursts) opened in Studio. Loud moments and Detect moments as
# timeline marks (Detect rows seeded for this clip: it proves the marks path, not the detector), undo/redo, rename,
# a region with Loop, region export, and reopen. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=640x360:rate=30:duration=30" \
  -f lavfi -i "aevalsrc='0.01*sin(2*PI*300*t)+0.8*sin(2*PI*900*t)*(between(t,5,5.4)+between(t,12,12.4)+between(t,20,20.4))':d=30" \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest /tmp/marks_test.mp4

list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-45}; }
box() { grep -o 'resource-id="[^"]*editor_timeline_view"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' /tmp/ui.xml | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' '; }
# open_marks: hold the time chip on the ruler; fall back to the floating "N marks" chip
open_marks() {
    dump; read -r tl tt tr tb <<<"$(box)"
    hold "$cx" "$((tt + dy))" 900; settle 3
    dump popup; grep -q "Marks &amp; regions" /tmp/ui.xml || { tap_text " mark"; settle 3; }
}
close_marks() { tap_text "Close bookmarks and regions" >/dev/null 2>&1 || key KEYCODE_BACK; settle 2; }
mp4s() { adb shell "find /sdcard/ /data/data/$PKG/ -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort; }

through_intro
settle 3
adb push /tmp/marks_test.mp4 /sdcard/Movies/marks_test.mp4 >/dev/null
URI=file:///sdcard/Movies/marks_test.mp4
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" -d "$URI" >/dev/null; settle 18
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot opened
dump; read -r tl tt tr tb <<<"$(box)"
cx=$(( (tl + tr) / 2 ))
echo "timeline $tl $tt $tr $tb"
for dy in 12 24 36 48 60 72 90; do
    tap "$cx" "$((tt + dy))"; settle 2; dump marks_try
    grep -q 'text="1 mark' /tmp/ui.xml && { echo "bookmark dropped at dy=$dy"; break; }
done
shot first_mark
open_marks
shot popup; list popup 60

echo "######## loud moments"
tap_text "oud moments" || tap_text "oud"; settle 8; shot loud_sheet; list loud_sheet 30
tap_text "Add marks" || tap_text "Add"; settle 4; shot loud_added; list loud_added 40

echo "######## rename"
grep -q "Marks &amp; regions" /tmp/ui.xml || open_marks
tap_text "Edit bookmark" >/dev/null 2>&1; settle 3; shot rename_open; list rename_open 20
adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 30); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "Verse"; settle 1
tap_text "=Save" || { key KEYCODE_BACK; settle 2; tap_text "=Save"; }
settle 3; shot renamed; list renamed 40

echo "######## undo twice, redo twice (popup closed first)"
close_marks
shot closed; list closed 40
for n in 1 2; do tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo"; settle 3; shot "undo_$n"; done
open_marks; shot after_undo_popup; list after_undo_popup 30; close_marks
for n in 1 2; do tap_text "btn_redo" >/dev/null 2>&1 || tap_text "Redo"; settle 3; done; shot redone
open_marks; shot after_redo_popup; list after_redo_popup 30

echo "######## a region, loop, export"
tap_text "=Set In" || tap_text "Set In"; settle 2
close_marks
dump; read -r tl tt tr tb <<<"$(box)"
swipe "$((tr * 3 / 4))" "$((tb - 30))" "$((tr / 4))" "$((tb - 30))" 600; settle 4; shot scrubbed
tap_text "End region here" || echo "NO End region here chip"; settle 3; shot region_made
open_marks
tap_text "=Regions" >/dev/null 2>&1; settle 2; shot regions_tab; list regions_tab 50
tap_text "Make this the active loop region" >/dev/null 2>&1; settle 1
tap_text "Loop off"; settle 2; shot loop_on; list loop_on 50
close_marks
tap_text "btn_play" >/dev/null 2>&1 || tap_text "Play"
for i in 1 2 3 4 5 6 7; do settle 3; dump; echo "playing $i: $(grep -o 'text="[0-9]*[0-9]:[0-9][0-9][^"]*"' /tmp/ui.xml | head -3 | tr '\n' ' ')"; done
shot looping
tap_text "btn_play" >/dev/null 2>&1 || tap_text "Pause"; settle 2
mp4s > /tmp/before.txt
open_marks; tap_text "=Regions" >/dev/null 2>&1; settle 2
shot before_export; tap_text "Export ·" || tap_text "Export"; settle 6; shot export_asked; list export_asked 30
tap_text "=Export" >/dev/null 2>&1; settle 40; shot export_after
mp4s > /tmp/after.txt
echo "== new files"; comm -13 /tmp/before.txt /tmp/after.txt | tee "$OUT/export_files.txt"
n=0; while read -r f; do n=$((n+1)); adb pull "$f" "$OUT/region_$n.mp4" >/dev/null && ffprobe -v error -show_entries format=duration -of compact "$OUT/region_$n.mp4"; done < "$OUT/export_files.txt"

echo "######## reopen keeps the marks"
adb shell "run-as $PKG sh -c 'ls files/faditor/projects/*'" | head -20
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
adb shell am force-stop "$PKG"; settle 3
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 18
shot reopened
open_marks; shot reopened_popup; list reopened_popup 40; close_marks

echo "######## Detect moments (rows seeded for this clip)"
DB="/data/data/$PKG/databases/digital_forensics.db"
NOW=$(( $(date +%s) * 1000 ))
{
    echo "INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('mm','$URI','marks_test.mp4',1000,30000,$NOW,$NOW,'LINKED');"
    n=0
    for spec in "PERSON person 0.91 8000" "PET dog 0.70 16000"; do
        n=$((n+1)); set -- $spec
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('me$n','mm','$1','$2',$4,$(($4+2000)),$3,1,$NOW,$NOW,$NOW,3,$3,0);"
    done
} > /tmp/seed.sql
adb push /tmp/seed.sql /data/local/tmp/seed.sql >/dev/null
if ! adb shell "ls $DB" >/dev/null 2>&1; then
    adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle 6
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 15
fi
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql" && echo seeded
open_marks
tap_text "Detect found" || tap_text "oments"; settle 8; shot detect_sheet; list detect_sheet 30
tap_text "Add marks" || tap_text "Add"; settle 4; shot detect_added; list detect_added 40
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
