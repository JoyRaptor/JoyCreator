# Nobody's moments may ever be lost: Detect opened on databases really made by every older version (stores/detect, made by each
# version's own classes), on a newer one, a damaged one and none at all, and the app killed at every step of a move. Also films
# renamed before the Library listed them. Throwaway emulator only. DetectStoreProbe (debug builds) does the killing.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; settle 5; adb wait-for-device
DIR="/data/data/$PKG/databases"; DB="$DIR/digital_forensics.db"
STORES="$HERE_LIB/stores/detect"
echo "stores: $STORES"; ls "$STORES"
W=/tmp/detectstore; mkdir -p $W
which sqlite3 >/dev/null || sudo apt-get install -y -q sqlite3 >/dev/null 2>&1
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS ($3)"; else echo "CHECK $1: FAIL ($3)"; fi; }
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }
quiet() { adb shell am force-stop "$PKG"; settle 1; }
detect() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle "${1:-10}"; }
door() { # door <done word> <extras...>
    local word=$1 i; shift
    adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room detect-store --es do "$@" >/dev/null
    for i in $(seq 1 120); do adb logcat -d -s DetectStore:V | grep -q "$word" && break; sleep 1; done
}
put() { # put <file> [wal]: this is the phone's store now, and the only one
    quiet
    adb shell "rm -f $DB $DB-* $DB.*"
    adb push "$1" "$DB" >/dev/null
    [ -n "$2" ] && adb push "$2" "$DB-wal" >/dev/null
    adb shell "chown $APPUID:$APPUID $DB*; chmod 660 $DB*; restorecon $DB*" >/dev/null 2>&1
}
fetch() { # the phone's store as it is now
    quiet
    rm -f $W/now.db*
    adb pull "$DB" $W/now.db >/dev/null 2>&1; adb pull "$DB-wal" $W/now.db-wal >/dev/null 2>&1
}
C1="event_uid,media_uid,event_type,start_ms,end_ms,round(confidence,4),bbox_norm,priority,thumbnail_ref"
M="media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status"
P="snapshot_uid,event_uid,media_uid,captured_epoch_ms,timeline_ms,event_type,class_name,round(confidence,4),image_uri"
sum() { sqlite3 "$1" "select $3 from $2 order by 1" 2>&1 | md5sum | cut -c1-12; }
n() { sqlite3 "$1" "select count(*) from $2" 2>/dev/null || echo 0; }
same() { # same <name> <store it was> <columns of a moment every version has>: every row is there, unchanged
    local e m p
    e=$([ "$(sum "$2" ai_event "$3")" = "$(sum $W/now.db ai_event "$3")" ] && echo yes)
    m=$([ "$(sum "$2" media_asset "$M")" = "$(sum $W/now.db media_asset "$M")" ] && echo yes)
    verdict "$1: every moment is there, unchanged" "$([ "$e$m" = yesyes ] && echo yes)" "$(n $W/now.db ai_event) of $(n "$2" ai_event) moments, $(n $W/now.db media_asset) of $(n "$2" media_asset) films"
    p=$(n "$2" ai_event_snapshot)
    [ "$p" = 0 ] || verdict "$1: every picture's line too" "$([ "$(sum "$2" ai_event_snapshot "$P")" = "$(sum $W/now.db ai_event_snapshot "$P")" ] && echo yes)" "$(n $W/now.db ai_event_snapshot) of $p"
}
good() { verdict "$1: the store is sound" "$([ "$(sqlite3 $W/now.db 'pragma integrity_check; pragma user_version' | tr '\n' ' ')" = "ok 5 " ] && [ -z "$(sqlite3 $W/now.db 'pragma foreign_key_check')" ] && echo yes)" "$(sqlite3 $W/now.db 'pragma integrity_check; pragma user_version' 2>&1 | tr '\n' ' ' | cut -c1-80)"; }
aside() { # aside <name> <store it was>: the store as it was is kept beside the new one
    local f got=0
    rm -rf $W/kept; mkdir $W/kept
    for f in $(adb shell "ls $DIR" | tr -d '\r' | grep '^digital_forensics.db\.'); do
        adb pull "$DIR/$f" $W/kept/ >/dev/null 2>&1
        [ "$(sum "$W/kept/$f" ai_event "$C1")" = "$(sum "$2" ai_event "$C1")" ] && got=$f
    done
    verdict "$1: a copy as it was is kept" "$([ "$got" != 0 ] && echo yes)" "$(ls $W/kept | tr '\n' ' ')"
}

through_intro
detect 8
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=320x180:rate=15:duration=6" -c:v libx264 -profile:v baseline -pix_fmt yuv420p /tmp/take.mp4
adb push /tmp/take.mp4 /data/local/tmp/take.mp4 >/dev/null
adb shell "mkdir -p /data/data/$PKG/files/seed && cp /data/local/tmp/take.mp4 /data/data/$PKG/files/seed/take.mp4 && chown -R $APPUID:$APPUID /data/data/$PKG/files/seed"
adb logcat -b crash -c

echo "--- a store from every version"
for v in 1 2 3 4 5; do
    put "$STORES/v$v.db"; detect; fetch
    same "version $v" "$STORES/v$v.db" "$C1"; good "version $v"
    [ $v = 5 ] || aside "version $v" "$STORES/v$v.db"
    [ $v = 1 ] && sqlite3 -header $W/now.db "select event_uid,class_name,detected_at_epoch_ms,status,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence from ai_event limit 3"
done
shot v5_detect

echo "--- left behind by a killed app: rows only in the write-ahead file"
for v in 3 5; do
    [ -f "$STORES/live-v$v.db-wal" ] || continue
    cp "$STORES/live-v$v.db" $W/live.db; cp "$STORES/live-v$v.db-wal" $W/live.db-wal; sqlite3 $W/live.db "pragma wal_checkpoint(truncate)" >/dev/null
    put "$STORES/live-v$v.db" "$STORES/live-v$v.db-wal"; detect; fetch
    same "version $v, killed" "$W/live.db" "$C1"; good "version $v, killed"
done

echo "--- a newer version's store, as after an older build is put back on top"
cp "$STORES/v5.db" $W/v9.db
sqlite3 $W/v9.db "alter table ai_event add column mood text; update ai_event set mood='calm'; create table later(id text primary key, x text); insert into later values('a','b'); update room_master_table set identity_hash='of another version'; pragma user_version=9"
put $W/v9.db; detect; fetch
same "newer" $W/v9.db "$C1"; good newer; aside newer $W/v9.db
echo "what only the newer one knew is in the copy: $(for f in $W/kept/*; do sqlite3 "$f" "select count(*) from ai_event where mood='calm'" 2>/dev/null; done | sort -n | tail -1) of 300"

echo "--- the same number, another shape"
cp "$STORES/v5.db" $W/odd.db
sqlite3 $W/odd.db "update room_master_table set identity_hash='of another build'"
put $W/odd.db; detect; fetch
same "another build" $W/odd.db "$C1"; good "another build"
door "done open" open
SAID=$(adb logcat -d -s DetectStore:V | grep -oE "opened: [0-9]+ moments|CHECK open.*" | tail -1 | tr -d '\r')
verdict "another build: Detect can open it" "$([ "$SAID" = "opened: 300 moments" ] && echo yes)" "$SAID"

echo "--- killed at every step of the move"
for v in 3 9; do
    SRC="$STORES/v$v.db"; [ $v = 9 ] && SRC=$W/v9.db
    for k in 1 2 3 4 5 6 7; do
        put "$SRC"
        door "killed at step\|done open\|no steps" open --ei stop $k
        SAID=$(adb logcat -d -s DetectStore:V | grep -o "killed at step.*\|no steps" | tail -1 | tr -d '\r')
        settle 1; detect 7; fetch
        same "version $v, killed at step $k (${SAID:-not killed})" "$SRC" "$C1"; good "version $v, step $k"; aside "version $v, step $k" "$SRC"
    done
done

echo "--- a full phone in the middle of the move"
put "$STORES/v3.db"
FREE=$(adb shell df -k /data | tail -1 | awk '{print $4}')
adb shell "fallocate -l $((FREE - 900))K /data/local/tmp/fill.bin"
for k in 1 2 3 4 5 6 7 8; do adb shell "dd if=/dev/zero of=/data/local/tmp/fill$k.bin bs=64k count=20" >/dev/null 2>&1; done
adb shell df -k /data | tail -1
detect; shot full_phone; quiet
adb shell "ls -l $DIR" | grep digital_forensics
adb shell "rm -f /data/local/tmp/fill*.bin"; settle 3
detect; fetch
same "a full phone, then room again" "$STORES/v3.db" "$C1"; good "a full phone, then room again"; aside "a full phone, then room again" "$STORES/v3.db"

echo "--- damaged, and gone"
put "$STORES/v5.db"; detect; quiet                  # opened once while healthy, as every phone's is
adb shell ls -l "$DIR" | grep forensics
SZ=$(adb shell stat -c %s "$DB" | tr -d '\r')
adb shell "dd if=/dev/urandom of=$DB bs=4096 seek=$((SZ / 8192)) count=6 conv=notrunc" >/dev/null 2>&1
detect; quiet; detect; quiet; detect; fetch       # found while in use, made again at the next start
same "damaged in the middle" "$STORES/v5.db" "$C1"; good "damaged in the middle"
put "$STORES/v5.db"; detect; quiet
adb shell "dd if=/dev/urandom of=$DB bs=4096 count=1 conv=notrunc" >/dev/null 2>&1
detect; fetch
same "its first page gone" "$STORES/v5.db" "$C1"; good "its first page gone"
put "$STORES/v5.db"; detect; quiet
adb shell "rm -f $DB $DB-wal $DB-shm"
detect; fetch
same "the file gone" "$STORES/v5.db" "$C1"; good "the file gone"

echo "--- only the pictures left"
quiet; adb shell "rm -f $DB $DB-* $DB.*"
S="/sdcard/Android/data/$PKG/files/FadCam/Forensics/Snapshots/20260202/film-x"
ffmpeg -v error -y -f lavfi -i "testsrc=size=200x200" -frames:v 1 /tmp/pic.jpg
adb shell "mkdir -p $S"
for k in 1 2 3; do adb push /tmp/pic.jpg "$S/moment-x_${k}000_pic-$k.jpg" >/dev/null; done
adb push /tmp/pic.jpg "$S/moment-y_9000_pic-9.jpg" >/dev/null
adb shell "chown -R $APPUID:ext_data_rw /data/media/0/Android/data/$PKG/files/FadCam" >/dev/null 2>&1
detect 12; shot only_pictures; fetch
verdict "pictures alone make their moments again" "$([ "$(n $W/now.db ai_event_snapshot)" = 4 ] && [ "$(n $W/now.db ai_event)" = 2 ] && echo yes)" "$(n $W/now.db ai_event_snapshot) pictures of 4, $(n $W/now.db ai_event) moments of 2"

echo "--- films renamed"
quiet; adb shell "rm -f $DB $DB-* $DB.*"
door "done renamed" renamed
adb logcat -d -s DetectStore:V | grep CHECK | sed 's/^.*DetectStore: //' | tr -d '\r'

verdict "no crash" "$([ "$(crashes)" = 0 ] && echo yes)" "$(crashes)"
adb logcat -d -b crash > "$OUT/crash_full.txt"; grep -A14 "Process: $PKG" "$OUT/crash_full.txt" | head -20
echo "script done"
