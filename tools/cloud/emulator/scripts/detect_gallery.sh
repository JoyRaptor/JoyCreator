# Detect's gallery can do what the old list of events could (FR1-d9): one card for each moment with its picture count, the
# other pictures in a row, only the surest, film here or gone, kinds of thing, most pictures first, a mark on what is new.
# Moments are rows written into the throwaway emulator's own store; no camera, no model.
. "$HERE_LIB/lib_app.sh"
start_clean
adb root >/dev/null 2>&1; settle 5; adb wait-for-device
DB="/data/data/$PKG/databases/digital_forensics.db"
SEED="/data/data/$PKG/files/seed"
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS ($3)"; else echo "CHECK $1: FAIL ($3)"; fi; }
is() { verdict "$1" "$([ "$2" = "$3" ] && echo yes)" "$3"; }
detect() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle "${1:-8}"; }
sql() { adb shell "sqlite3 $DB \"$1\"" | tr -d '\r'; }
nodes() { # nodes <attribute to print> <regex on id, text or description>: what the screen shows, top to bottom
    dump
    python3 - "$1" "$2" <<'PY'
import re, sys, xml.etree.ElementTree as E
try: t = E.parse('/tmp/ui.xml')
except Exception: sys.exit()
for n in t.iter('node'):
    if any(re.search(sys.argv[2], n.get(k) or '') for k in ('resource-id', 'text', 'content-desc')): print(n.get(sys.argv[1]))
PY
}
cards() { nodes text 'text_gallery_title$' | sed 's/.*[: ]//' | tr 'A-Z' 'a-z' | tr '\n' ' ' | sed 's/ $//'; }
sheet() { tap_text "button_gallery_sort"; settle 3; }
shut() { key 4; settle 2; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -o "$PKG/[A-Za-z0-9_.]*" | sed 's/.*\.//'; }

through_intro
detect 8
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
T=$(( $(adb shell date +%s | tr -d '\r') * 1000 ))          # the gallery was opened before this: what follows is new
settle 25
adb shell am force-stop "$PKG"
W=/tmp/dgal; mkdir -p $W
ffmpeg -loglevel error -y -f lavfi -i testsrc2=s=640x360:d=20:r=24 -c:v libx264 -pix_fmt yuv420p $W/take.mp4
adb shell mkdir -p "$SEED"
adb push $W/take.mp4 "$SEED/take.mp4" >/dev/null
film() { echo "INSERT INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('$1','file://$SEED/$2','$2',1048576,20000,$T,$T,'LINKED');"; }
i=0
moment() { # moment <uid> <film> <type> <kind> <captured from> <confidence of each picture...>
    local m=$1 f=$2 t=$3 k=$4 at=$5 best=0 c n=0; shift 5
    for c in "$@"; do best=$(python3 -c "print(max($best,$c))"); done
    echo "INSERT INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('$m','$f','$t','$k',2000,9000,$best,1,$at,$at,$at,3,$best,0);"
    for c in "$@"; do
        i=$((i + 1)); n=$((n + 1))
        ffmpeg -loglevel error -y -ss $((i * 2)) -i $W/take.mp4 -frames:v 1 $W/p$i.jpg
        adb push $W/p$i.jpg "$SEED/p$i.jpg" >/dev/null </dev/null
        echo "INSERT INTO ai_event_snapshot (snapshot_uid,event_uid,media_uid,captured_epoch_ms,timeline_ms,event_type,class_name,confidence,image_uri) VALUES ('s$i','$m','$f',$((at + n * 1000)),$((n * 2000)),'$t','$k',$c,'file://$SEED/p$i.jpg');"
    done
}
{
    film here take.mp4; film gone lost.mp4
    moment mcat gone PET cat $((T - 172800000)) 0.55
    moment mdog here PET dog $((T + 1000)) 0.60 0.90 0.70 0.66
    moment mcar here VEHICLE car $((T + 10000)) 0.80 0.62
    moment mman here PERSON person $((T + 20000)) 0.50
} > $W/seed.sql
adb push $W/seed.sql /data/local/tmp/seed.sql >/dev/null
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql"
adb shell "chown -R $APPUID:$APPUID $SEED $DB $DB-wal $DB-shm; restorecon -R /data/data/$PKG" >/dev/null 2>&1
echo "seeded: $(sql 'select count(*) from ai_event_snapshot') pictures"
adb logcat -b crash -c

detect 10
shot gallery; dump gallery
is "every picture is there" 8 "$(nodes content-desc 'chip_gallery_all$' | grep -o '[0-9]*')"
verdict "new moments carry a mark" "$([ -n "$(nodes content-desc 'dot_gallery_new$')" ] && echo yes)" "$(nodes content-desc 'dot_gallery_new$' | wc -l) marks on screen"

sheet; shot sheet; dump sheet
tap_text "One card for each moment"; settle 2; shot sheet_one_card
shut; shot one_card
is "one card for each moment" "person car dog cat" "$(cards)"
is "each says how many pictures it has" "2 pictures 4 pictures" "$(nodes content-desc 'text_gallery_index$' | grep picture | tr '\n' ' ' | sed 's/ $//')"
is "what is new is marked, the old one is not" 3 "$(nodes content-desc 'dot_gallery_new$' | wc -l)"

sheet; tap_text "Most pictures"; settle 2; shut
is "most pictures first" "dog car person cat" "$(cards)"
shot most_pictures
sheet; tap_text "Only the surest"; settle 2; shot sheet_surest; shut
is "only the surest" "dog car" "$(cards)"
shot only_surest
sheet; tap_text "Show everything"; settle 2; shut
is "show everything" "dog car person cat" "$(cards)"
sheet; tap_text "=Gone"; settle 2; shut
is "only those whose video is gone" "cat" "$(cards)"
sheet; tap_text "Show everything"; settle 2; swipe 540 1700 540 900; settle 2; tap_text "=Car  1"; settle 2; shot sheet_kind; shut
is "only one kind of thing" "car" "$(cards)"

adb shell am force-stop "$PKG"; settle 1; detect 10
is "after a restart: same order and cards, nothing held back" "dog car person cat" "$(cards)"

tap_text "text_gallery_title"; settle 4                      # the dog, first
shot viewer; dump viewer
is "the moment's pictures in a row" 4 "$(nodes content-desc '^Picture [0-9] of 4' | wc -l)"
before=$(nodes text 'imageViewerMeta$')
tap_text "Picture 4 of 4"; settle 2; shot viewer_other
after=$(nodes text 'imageViewerMeta$')
verdict "a tap shows another one" "$(echo "$after" | grep -q '66%' && [ "$before" != "$after" ] && echo yes)" "$before / $after"
tap_text "Play the video from here"; settle 5; shot film
is "the video opens in our own player" PlayerActivity "$(front)"
key 4; settle 3; [ "$(front)" = PlayerActivity ] && { key 4; settle 3; }
key 4; settle 3; [ "$(front)" = ImageViewerActivity ] && { key 4; settle 3; }
is "opened: no longer new" 2 "$(nodes content-desc 'dot_gallery_new$' | wc -l)"
sheet; swipe 540 1700 540 900; settle 2; tap_text "new moments as seen"; settle 2; shut
is "all marked as seen" 0 "$(nodes content-desc 'dot_gallery_new$' | wc -l)"

# A card that stands for a moment brings all of its pictures along, and says so before deleting.
hold_text "text_gallery_title"; settle 2; shot chosen
is "choosing it says how many pictures that is" "4 pictures" "$(nodes text 'detect_wall_count$')"
files() { adb shell "ls $SEED" | tr -d '\r' | grep -c jpg; }
tap_text "detect_wall_trash"; settle 2; shot ask_delete; dump ask_delete
is "one tap on Trash only asks" "8 8" "$(sql 'select count(*) from ai_event_snapshot') $(files)"
tap_text "detect_wall_trash"; sleep 2; adb exec-out screencap -p > "$OUT/deleted.png"
is "the four are gone, the rest stayed" "4 4" "$(sql 'select count(*) from ai_event_snapshot') $(files)"
tap_text "=Undo"; settle 4; shot undone
is "Undo brings them back as they were" "8 8 4" "$(sql 'select count(*) from ai_event_snapshot') $(files) $(sql "select count(*) from ai_event_snapshot where event_uid='mdog' and class_name='dog'")"
is "and on the wall" "dog car person cat" "$(cards)"

# Back lets go of the choice first; it does not leave the room.
hold_text "text_gallery_title"; settle 2; key 4; settle 2; dump after_back
is "Back ends choosing and stays in Detect" "8 pictures" "$(nodes text 'detect_wall_count$' | grep -o '^[0-9]* pictures')"

# The bar's other buttons: a copy in Downloads, and a film of the chosen ones (FR1-d4).
hold_text "text_gallery_title"; settle 2
tap_text "detect_wall_save"; settle 3; shot save_sheet; dump save_sheet
tap_text "Copy to Downloads"; settle 12
is "four copies in Downloads, none left Detect" "4 8" "$(adb shell 'ls "/sdcard/Download/Joy Creator"' 2>/dev/null | tr -d '\r' | grep -c jpg) $(files)"
hold_text "text_gallery_title"; settle 2
tap_text "detect_wall_studio"; settle 12; shot studio
is "Studio opens with them" FaditorEditorActivity "$(front)"
dump studio
is "as pictures it can show" 0 "$(grep -c -i 'relink\|MISSING' "$OUT/ui_studio.xml")"
key 4; settle 4; [ "$(front)" = FaditorEditorActivity ] && { key 4; settle 4; }
is "no crash" 0 "$(adb logcat -d -b crash | grep -c "Process: $PKG")"
adb logcat -d -b crash | head -30
