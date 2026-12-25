# FR2-d: the Joy Creator folder is kept in step by a sync app, which renames and half-writes files while recordings are copied.
# Whatever it does, each film must stay whole somewhere and no original may go while its copy is not whole.
# VERDICT lines: batch, half-written, renamed, half-written later, back, part taken away, half fetched, same size, fetched, real, crash.
. "$HERE_LIB/lib_owed.sh"
start_clean
say() { echo "$*" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"; REAL="/storage/emulated/0/Android/data/$PKG/files"; IN="$FILES/FadCam/Camera/Back"
D=/sdcard/Documents/JoyCreatorTest; WR="$D/.joycreator/Writing"; PROJ=/data/data/$PKG/files/faditor/projects
W=$(mktemp -d); BIG=600000000; MEDDLE=
# takes <what> …: runs the debug door and prints its lines. With MEDDLE set, that is done on the phone once a copy is 5 MB on its way
takes() {
    local what=$1; shift
    local i; for i in $(seq 1 30); do adb logcat -c; sleep 1; adb logcat -d -s RoomDoor | grep -q "takes: " || break; done
    : > "$W/meddled.txt"
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room takes --es do "$what" "$@" >/dev/null
    [ -n "$MEDDLE" ] && ADB_TIMEOUT=100 adb shell "for i in \$(seq 1 4000); do s=\$(stat -c %s $WR/move-* 2>/dev/null | sort -n | tail -1); if [ \"\${s:-0}\" -gt 5000000 ]; then $MEDDLE; echo meddled at \$s; break; fi; done" | tee "$W/meddled.txt"
    for i in $(seq 1 90); do adb logcat -d -s RoomDoor | grep -q "takes: done" && break; sleep 1; done
    adb logcat -d -s RoomDoor | grep -o "takes: [cnf].*" | tr -d '\r'
}
# caught <verdict>: the meddling came while the big film was part way
caught() {
    local at; at=$(grep -o "meddled at [0-9]*" "$W/meddled.txt" | grep -o "[0-9]*$")
    [ "${at:-0}" -gt 0 ] && [ "$at" -lt $BIG ] && { echo "INFO $1: meddled at $at of $BIG bytes"; return 0; }
    say "VOID $1: the copy was not caught being written (${at:-never})"; return 1
}
sum() { adb shell "sha256sum '$1' 2>/dev/null" | cut -c1-64; }
# film <a|b|big>: is it whole inside, is it whole in the folder itself (under any name), and does its project play the right bytes
film() {
    local f=$1 want u; want=$(cat "$W/$f.sum"); INSIDE=no; FOLDER=no; PLAYS=no
    [ "$(sum "$IN/TEST fr2d $f.mp4")" = "$want" ] && INSIDE=yes
    adb shell "sha256sum $D/*.mp4 2>/dev/null" | grep -q "$want" && FOLDER=yes
    u=$(adb shell "cat $PROJ/WALK-$f/project.json" | tr -d '\r' | grep -o '"sourceUri" *: *"[^"]*"' | head -1 | sed 's/^"sourceUri" *: *"//; s/"$//; s#\\/#/#g; s/\\u003d/=/g')
    case "$u" in
        content:*) [ "$(adb exec-out content read --uri "$u" 2>/dev/null | sha256sum | cut -c1-64)" = "$want" ] && PLAYS=folder ;;
        *) [ "$INSIDE" = yes ] && PLAYS=inside ;;
    esac
    echo "INFO $f: inside $INSIDE, folder $FOLDER, its project plays: $PLAYS ($u)"
}
log() { echo "INFO log: $(adb shell "run-as $PKG cat files/recordings_move/log.txt" | tr -d '\r' | grep "$1" | cut -f1,3,9)"; }

adb shell mkdir -p $D
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 3
choose_folder || { say "VERDICT FAIL setup: no folder chosen"; exit 0; }
adb shell "mkdir -p $IN"; day=1
for f in a b big; do                                    # the oldest goes first, so big is copied last
    n=4000000; [ $f = big ] && n=$BIG
    head -c $n /dev/urandom > "$W/$f.mp4"; sha256sum < "$W/$f.mp4" | cut -c1-64 > "$W/$f.sum"
    adb push "$W/$f.mp4" /data/local/tmp/$f.bin >/dev/null
    adb shell "cp /data/local/tmp/$f.bin '$IN/TEST fr2d $f.mp4' && touch -d 2026-12-0${day}T10:00:00 '$IN/TEST fr2d $f.mp4'"; day=$((day + 1))
    seed_project "WALK-$f" "Walk $f" '{"clips":[{"id":"TEST-c1","sourceUri":"file://'"$REAL"'/FadCam/Camera/Back/TEST%20fr2d%20'"$f"'.mp4","inPointMs":0,"outPointMs":3000,"sourceDurationMs":4000}],"rippleMode":"ripple"}'
done
adb shell "rm /data/local/tmp/big.bin; cp /data/local/tmp/a.bin '$IN/a real one.mp4' && touch -d 2026-11-01T10:00:00 '$IN/a real one.mp4'"
adb shell am force-stop "$PKG"; settle 2
ok=1; for f in a b big; do film $f; [ "$PLAYS" = inside ] || ok=0; done
[ $ok = 1 ] || { say "VERDICT FAIL setup: not whole before anything ran"; exit 0; }

# a batch: one at a time, the oldest first
got=$(takes move --ei most 1); echo "$got"
film a; p=$PLAYS; film b
[ "$p" = folder ] && [ "$FOLDER" = no ] && echo "$got" | grep -q "copied 1 " && say "VERDICT PASS batch: one at a time, the oldest first" || say "VERDICT FAIL batch: $got"

# while the big one is copied, the sync app renames a finished copy and cuts the one being written short
MEDDLE="mv '$D/TEST fr2d a.mp4' '$D/TEST fr2d a (conflicted copy).mp4'; truncate -s 3000000 $WR/move-*"
got=$(takes move); echo "$got"; MEDDLE=
film big; log big.mp4; left=$(adb shell "ls $D/" | grep -c "big")
caught half-written && { [ "$INSIDE$FOLDER$PLAYS$left" = yesnoinside0 ] && say "VERDICT PASS half-written: the spoiled copy is not used, the film stays inside" || say "VERDICT FAIL half-written: inside $INSIDE folder $FOLDER plays $PLAYS files $left"; }
got=$(takes move); echo "$got"; adb shell "ls -l $D/"
film a; [ "$PLAYS" = folder ] && say "VERDICT PASS renamed: the project follows the copy to its new name" || say "VERDICT FAIL renamed: $PLAYS"
film big; [ "$PLAYS$FOLDER" = folderyes ] && say "VERDICT PASS half-written later: the next go copies it whole" || say "VERDICT FAIL half-written later: $PLAYS"

# all back, then the copy being written is taken away under the app
got=$(takes back); echo "$got"; ok=1; for f in a b big; do film $f; [ "$INSIDE$FOLDER$PLAYS" = yesnoinside ] || ok=0; done
[ $ok = 1 ] && say "VERDICT PASS back: after a rename too, every project plays the one inside again" || say "VERDICT FAIL back"
MEDDLE="mv $WR/move-* '$D/.joycreator/taken away by sync.tmp'"
got=$(takes move); echo "$got"; MEDDLE=
film big; log big.mp4; first=$INSIDE$PLAYS; caught "part taken away" && c=1 || c=0
got=$(takes move); echo "$got"; film big
[ $c = 1 ] && { [ "$first" = yesinside ] && [ "$INSIDE$FOLDER$PLAYS" = yesyesfolder ] && say "VERDICT PASS part taken away: the film stays inside, the next go copies it" || say "VERDICT FAIL part taken away: first $first, then inside $INSIDE folder $FOLDER plays $PLAYS"; }

# during its day the sync app swaps one copy for the first half of it, and another for one of the right length with wrong bytes
adb shell "cd /data/local/tmp && head -c 2000000 b.bin > half.bin && cp half.bin '$D/TEST fr2d b.mp4' && cp half.bin empty.bin && truncate -s 4000000 empty.bin && cp empty.bin '$D/TEST fr2d a.mp4'; ls -l $D/"
got=$(takes run --el ahead_h 25); echo "$got"
film b; [ "$INSIDE" = yes ] && say "VERDICT PASS half fetched: the original stays while the copy is half there" || say "VERDICT FAIL half fetched: the original is gone and the copy is half"
film a; log " a.mp4"; [ "$INSIDE" = yes ] && say "VERDICT PASS same size: the original stays when the copy has the right length and wrong bytes" || say "VERDICT FAIL same size: the original is gone"
say "INFO same size: its project plays: $PLAYS"
adb shell "cp /data/local/tmp/b.bin '$D/TEST fr2d b.mp4'"
got=$(takes run --el ahead_h 26); echo "$got"
film b; [ "$INSIDE$PLAYS" = nofolder ] && say "VERDICT PASS fetched: once the copy is whole the original goes to Trash" || say "VERDICT FAIL fetched: inside $INSIDE plays $PLAYS"
[ "$(sum "$IN/a real one.mp4")" = "$(cat "$W/a.sum")" ] && say "VERDICT PASS real: the film that is not ours never moved" || say "VERDICT FAIL real"
adb shell "run-as $PKG cat files/recordings_move/log.txt" > "$OUT/log_end.txt"; adb shell "ls -lR $D/" > "$OUT/folder_end.txt"
if adb logcat -d -b crash | grep -q "$PKG"; then say "VERDICT FAIL crash"; adb logcat -d -b crash | head -40; else say "VERDICT PASS no crash"; fi
