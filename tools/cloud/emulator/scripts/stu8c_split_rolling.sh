# STU-8c (12-22): Split tapped while the film PLAYS cuts at the frame that is on screen, as a pause does, not at the player's clock
# further on (a slow emulator is many frames behind, so the two differ here). The app logs both: "Pause rests on the picture:
# clock= drawn= rest=" and "splitAtPlayhead: playhead=". The saved cut must be the drawn frame's time.
# On the app from before there is no such rest at a split, and the first check fails.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
ffmpeg -v error -f lavfi -i "testsrc2=s=1280x720:r=30:d=40" -f lavfi -i "sine=f=440:d=40" -c:v libx264 -preset ultrafast -pix_fmt yuv420p \
    -c:a aac -y /tmp/TEST_rollB.mp4 && adb push /tmp/TEST_rollB.mp4 "$MEDIA/TEST_rollB.mp4" >/dev/null || { say "FAIL no test film"; finish; }
make_project rows_roll "$MEDIA/TEST_rollB.mp4" "" || { say "FAIL the door made no project"; finish; }
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
seek 20
tap $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * 40 / 100 )); settle 2
dump ready
PLAY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_play_pause" | head -1)
SPLIT=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Split" | head -1)
[ -n "$PLAY" ] && [ -n "$SPLIT" ] || { say "FAIL Play ($PLAY) or Split ($SPLIT) is not on screen"; shot no_buttons; finish; }
adb logcat -c
tap $PLAY; settle 5
tap $SPLIT; settle 6
shot after_split
adb logcat -d | grep -oE "Pause rests on the picture: .*|splitAtPlayhead: .*" | tee -a "$OUT/result.txt"
DRAWN=$(adb logcat -d | grep -o "Pause rests on the picture: .*" | tail -1 | grep -oE "drawn=[0-9]+" | cut -d= -f2)
CLOCK=$(adb logcat -d | grep -o "Pause rests on the picture: .*" | tail -1 | grep -oE "clock=[0-9]+" | cut -d= -f2)
CUT=$(field "tl['clips'][0]['outPointMs']"); N=$(field "len(tl['clips'])")
check "STU-8c Split while playing rests on the drawn frame first (drawn ${DRAWN:-none}, clock ${CLOCK:-none})" "$([ -n "$DRAWN" ] && echo 1)"
D=$(( ${CUT:-0} - ${DRAWN:-999999} )); [ $D -lt 0 ] && D=$(( -D ))
check "STU-8c the film is cut there: $N clips, the first ends at $CUT ms, $D ms from the drawn frame" "$([ "$N" = 2 ] && [ $D -le 2 ] && echo 1)"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_roll'" >/dev/null; settle 3
finish
