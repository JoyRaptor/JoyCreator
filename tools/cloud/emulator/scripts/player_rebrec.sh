# REB-REC (12-10): Joy Creator's own video player, the owner's picks (K2 B3 C2 D1 E2 F1 I1, Joybot holds the old menu).
# Opens a test recording straight in com.fadcam.ui.player.PlayerActivity (rooted am start), then checks: it plays with
# the big pause and Joybot showing; a sideways slide seeks; a tap brings the controls back; Joybot opens his chat with the
# player's buttons; "Save this frame" saves a picture; "Delete" asks on the player (cancelled here); Back keeps the place
# and reopening offers "Start over"; a swipe down from the top closes. Writes PASS/FAIL lines to result.txt. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
for p in POST_NOTIFICATIONS READ_MEDIA_IMAGES READ_MEDIA_VIDEO READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done

# A 30 s test recording (paused before Back, so reopening lands mid-video) (a screen recording of the lobby), filed where the app's own recordings live.
through_intro
settle 3
REC="/sdcard/Android/data/$PKG/files/FadCam/Camera"
NAME="FadCam_20261210_120000.mp4"
adb shell mkdir -p "$REC"
# adb calls are cut off at 40 s here (lib.sh), which left a 60 s recording broken: record 30 s inside the limit.
ADB_TIMEOUT=50 adb shell screenrecord --time-limit 30 /sdcard/rebrec_take.mp4 >/dev/null 2>&1
adb shell cp /sdcard/rebrec_take.mp4 "$REC/$NAME"
# Files made by the shell belong to the shell: hand this one to the app (a file it cannot read failed run 48517290458).
APPUID=$(adb shell pm list packages -U "$PKG" | grep -o 'uid:[0-9]*' | head -1 | cut -d: -f2)
[ -n "$APPUID" ] && adb shell su 0 chown "$APPUID:$APPUID" "$REC/$NAME"
adb shell su 0 chmod 666 "$REC/$NAME"
adb shell ls -l "$REC/$NAME"
# Can the app's own user read it? (runs 48517290458 and 48525806760: FileDataSourceException on this path)
[ -n "$APPUID" ] && echo "app-uid read: $(adb shell su "$APPUID" sh -c "'head -c 8 $REC/$NAME | wc -c'" 2>&1 | tr -d '\r')"
# The Library opens most videos by their media link: file a copy in Movies, have it scanned, open that.
MOV="/sdcard/Movies/$NAME"
adb shell cp /sdcard/rebrec_take.mp4 "$MOV"
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$MOV" >/dev/null 2>&1; settle 4
MID=$(adb shell content query --uri content://media/external/video/media --projection _id --where "\"_display_name='$NAME'\"" 2>/dev/null | grep -o '_id=[0-9]*' | head -1 | cut -d= -f2)
# Opened as the Library opens a recording: its file and its kind (CAMERA), so Delete can move it (a bare media link
# cannot go to Recently deleted, run 48603025965). The scanned copy only proves the media link plays too.
echo "media link: content://media/external/video/media/${MID:-none}"; URI="file://$REC/$NAME"
echo "player opens: $URI"
open_player() {
    adb shell su 0 am start -W -n "$PKG/com.fadcam.ui.player.PlayerActivity" -d "$URI" \
        --es item_display_name "$NAME" --es item_category CAMERA >/dev/null 2>&1
    settle "${1:-4}"
}
# Joybot's buttons sit in one sideways row: slide it until a label shows (at most four slides).
reveal() {
    local i y
    for i in 1 2 3 4; do
        [ "$(count "reveal_$i" "=$1" 2>/dev/null)" != "0" ] && return 0
        y=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "^Share |" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2+$4)/2)}')
        swipe $((WD * 85 / 100)) "${y:-$((HT * 88 / 100))}" $((WD * 15 / 100)) "${y:-$((HT * 88 / 100))}" 400; settle 1
    done
    return 1
}
key 3; settle 2
open_player
shot player_open
case "$(front)" in *ui.player.PlayerActivity*) say "PASS the new player opens a recording" ;; *) say "FAIL the new player did not open ($(front))" ;; esac
if has_soon player_open "Pause"; then say "PASS it plays at once (the big button says Pause)"; else say "FAIL no Pause button: not playing? (player_open.png)"; fi
if has_soon player_open "Joybot: share"; then say "PASS Joybot sits on the player"; else say "FAIL no Joybot on the player (player_open.png)"; fi
if has_soon player_open "Back 10 seconds" && has player_open "Forward 10 seconds"; then say "PASS skip buttons either side of play"; else say "LOOK skip buttons not found by label (player_open.png)"; fi

# Controls fade while it plays; a tap brings them back.
settle 6
shot player_faded
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); WD=${W%x*}; HT=${W#*x}
tap $((WD / 2)) $((HT * 2 / 3)); settle 2
shot player_tapped
if has player_tapped "Joybot: share"; then say "PASS a tap shows the controls and Joybot"; else say "FAIL a tap did not bring the controls back (player_tapped.png)"; fi

# A sideways slide in the middle seeks forward.
before=$(adb shell dumpsys media_session 2>/dev/null | grep -m1 -o "position=[0-9]*" | cut -d= -f2)
swipe $((WD / 4)) $((HT / 2)) $((WD * 3 / 4)) $((HT / 2)) 600; settle 2
adb logcat -d -s PlayerHolder:* | tail -4
shot player_seek
say "LOOK sideways slide: compare player_tapped.png and player_seek.png time labels (media_session before: ${before:-n/a})"
# Pause now, so the place is mid-video when Back is pressed later (the video is only 30 s).
tap_text "=Pause" >/dev/null 2>&1 || { tap $((WD / 2)) $((HT / 2)); settle 1; tap_text "=Pause" >/dev/null 2>&1; }
settle 2
has player_paused "=Play" && say "PASS the big button pauses" || say "LOOK could not confirm the pause (player_paused.png)"

# Joybot: his chat with the player's buttons. If the screen dump fails, his place: 40 dp in, 108 dp up from the bottom.
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1); DEN=${DEN:-420}
if ! tap_text "Joybot: share" >/dev/null; then
    # by place: the first tap shows the controls if they had faded; a second only while still on the player
    JX=$((40 * DEN / 160)); JY=$((HT - 108 * DEN / 160)); echo "Joybot tapped by place at $JX $JY"
    tap $JX $JY; settle 3
    case "$(front)" in *ui.player.PlayerActivity*) dump >/dev/null 2>&1; tap $JX $JY ;; esac
fi
settle 6
shot player_chat
case "$(front)" in
    *ChatAssistantActivity*|*ui.player.PlayerActivity*) : ;;
    *) say "FAIL Joybot's chat did not open ($(front))" ;;
esac
dump player_chat >/dev/null
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
ok=1; for b in "Share" "Edit in Studio" "Save this frame" "Details"; do has player_chat "=$b" || { ok=0; echo "missing button: $b"; }; done
if [ $ok = 1 ]; then say "PASS Joybot's chat carries the player's buttons (Share, Edit in Studio, Save this frame, Details, Delete)"; else say "FAIL some player buttons missing in Joybot's chat (player_chat.png)"; fi

tap_text "=Save this frame" >/dev/null; settle 5
shot player_frame
if has player_frame "Frame saved"; then say "PASS Save this frame saved a picture (no AI connected)"; else say "FAIL no 'Frame saved' after Save this frame (player_frame.png)"; fi
adb shell "ls /sdcard/Pictures/'Joy Creator'/ 2>/dev/null" | tail -3

# Delete asks on the player; cancel it (the agent's own test file stays, removed at the end).
reveal "Delete" && say "PASS Joybot's button row reaches Delete" || say "FAIL no Delete in Joybot's button row"
tap_text "=Delete" >/dev/null; settle 1
shot player_delete_chat
echo "after Delete: $(front)"
settle 4
shot player_delete
if has player_delete "Recently deleted?"; then say "PASS Delete asks first, on the player"; else say "FAIL Delete did not ask (player_delete.png; front $(front))"; fi
tap_text "Cancel" >/dev/null 2>&1; settle 2
adb shell ls "$REC/$NAME" >/dev/null 2>&1 && say "PASS cancelling keeps the video" || say "FAIL the video went after Cancel"

# Back keeps the place; reopening offers Start over.
case "$(front)" in *ChatAssistantActivity*) key 4; settle 2 ;; esac
settle 4
key 4; settle 3
case "$(front)" in *ui.player.PlayerActivity*) say "FAIL Back did not close the player" ;; *) say "PASS Back closes the player" ;; esac
open_player 1
shot player_resume
if has player_resume "Start over"; then say "PASS reopening carries on, with Start over"; else say "FAIL no Start over on reopening (player_resume.png)"; fi

# A swipe down from the top closes (no top bar).
swipe $((WD / 2)) $((HT / 20)) $((WD / 2)) $((HT / 2)) 300; settle 3
case "$(front)" in *ui.player.PlayerActivity*) say "FAIL a swipe down from the top did not close the player" ;; *) say "PASS a swipe down from the top closes" ;; esac

adb logcat -d -b crash | tail -20
adb logcat -d -b crash | grep -q "com.fadcam" && say "FAIL a crash was logged (see log)" || say "PASS no crash"
adb shell rm -f "/sdcard/Android/data/$PKG/files/FadCam/Camera/$NAME" "$MOV" /sdcard/rebrec_take.mp4
key 3
