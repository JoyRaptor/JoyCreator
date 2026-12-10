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

# A test recording (paused before Back, so reopening lands mid-video), filed where the app's own recordings live.
through_intro
settle 3
REC="/sdcard/Android/data/$PKG/files/FadCam/Camera"
NAME="FadCam_20261210_120000.mp4"
adb shell mkdir -p "$REC"
# adb calls are cut off at 40 s here (lib.sh), which left a 60 s recording broken: record 30 s inside the limit.
# A real phone recording from the repo (48 s, Note 9 screen capture): the emulator's own screenrecord of a still screen
# could not be sought (every seek fell back to 0 s, runs 48645113399/48649356713). screenrecord stays as the fallback.
CLIP="$HERE_LIB/../../../tasks/screens/fx1-20261116/four-moves-note9.mp4"
if [ -f "$CLIP" ] && ADB_TIMEOUT=90 adb push "$CLIP" /sdcard/rebrec_take.mp4 >/dev/null 2>&1; then echo "test video: repo clip"
else ADB_TIMEOUT=50 adb shell screenrecord --time-limit 30 /sdcard/rebrec_take.mp4 >/dev/null 2>&1; echo "test video: screenrecord"; fi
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
    for i in 1 2 3 4 5 6 7 8; do
        [ "$(count "reveal_$i" "=$1" 2>/dev/null)" != "0" ] && return 0
        y=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "^Share |" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2+$4)/2)}')
        swipe $((WD * 85 / 100)) "${y:-$((HT * 88 / 100))}" $((WD * 15 / 100)) "${y:-$((HT * 88 / 100))}" 400; settle 1
    done
    return 1
}
# While a video plays the screen never goes idle, so the screen reader cannot read it (and this test video is a
# recording of the lobby, so a playing picture looks like the lobby). Playing is read from the player's own log; the
# controls coming and going from Joybot's purple orb in the screenshot; the reading checks run while paused.
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); WD=${W%x*}; HT=${W#*x}
# orb <name>: purple pixels where Joybot sits (lower left) in shots/<name>
orb() {
    python3 - "$OUT/$(ls "$OUT" | grep -m1 "_$1.png$")" <<'PY'
import struct, sys, zlib
# Plain PNG reader (8-bit RGB/RGBA, no ffmpeg on some runners): counts Joybot's purple where he sits, lower left.
d = open(sys.argv[1], "rb").read()
pos, idat, W, H, ct = 8, b"", 0, 0, 2
while pos < len(d):
    n, k = struct.unpack(">I4s", d[pos:pos + 8]); body = d[pos + 8:pos + 8 + n]; pos += 12 + n
    if k == b"IHDR": W, H, bd, ct = struct.unpack(">IIBB", body[:10])
    elif k == b"IDAT": idat += body
bpp = {2: 3, 6: 4}.get(ct)
if not bpp or not W: print(-1); sys.exit()
raw = zlib.decompress(idat); st = W * bpp; prev = bytearray(st); rows = []
for y in range(H):
    f = raw[y * (st + 1)]; cur = bytearray(raw[y * (st + 1) + 1:(y + 1) * (st + 1)])
    for x in range(st):
        a = cur[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
        if f == 1: cur[x] = (cur[x] + a) & 255
        elif f == 2: cur[x] = (cur[x] + b) & 255
        elif f == 3: cur[x] = (cur[x] + (a + b) // 2) & 255
        elif f == 4:
            pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
            cur[x] = (cur[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    rows.append(cur); prev = cur
n = 0
for y in range(int(H * 0.84), int(H * 0.95), 10):
    row = rows[y]
    for x in range(0, int(W * 0.16), 10):
        r, g, b = row[x * bpp], row[x * bpp + 1], row[x * bpp + 2]
        if r > 120 and b > 180 and g < 110: n += 1
print(n)
PY
}
key 3; settle 2
adb logcat -c
open_player 3
shot player_open
case "$(front)" in *ui.player.PlayerActivity*) say "PASS the new player opens a recording" ;; *) say "FAIL the new player did not open ($(front))" ;; esac
plog=$(adb logcat -d -s PlayerHolder:* ExoPlayerImplInternal:E 2>/dev/null)
if echo "$plog" | grep -q "Playback state changed to: READY" && ! echo "$plog" | grep -q "Playback error"; then
    say "PASS it plays at once (the player is READY, no playback error)"
else say "FAIL it does not play (player log: $(echo "$plog" | grep -m1 -o 'Playback error\|state changed to: [A-Z]*'))"; fi
o_open=$(orb player_open)

# Controls fade while it plays; a tap brings them back.
settle 6
shot player_faded; o_faded=$(orb player_faded)
tap $((WD / 2)) $((HT * 2 / 3)); settle 1
shot player_tapped; o_tapped=$(orb player_tapped)
echo "Joybot orb pixels: open $o_open, faded $o_faded, tapped $o_tapped"
if [ "$o_faded" -lt $((o_open / 4)) ] 2>/dev/null; then say "PASS the controls fade while it plays"; else say "FAIL the controls did not fade ($o_open -> $o_faded)"; fi
if [ "$o_tapped" -gt $((o_open / 2)) ] 2>/dev/null; then say "PASS a tap brings the controls and Joybot back"; else say "FAIL a tap did not bring the controls back ($o_faded -> $o_tapped)"; fi

# A sideways slide in the middle seeks forward (read from the player's log).
adb logcat -c
swipe $((WD / 4)) $((HT / 2)) $((WD * 3 / 4)) $((HT / 2)) 600; settle 2
seeks=$(adb logcat -d -s PlayerHolder:* | grep -c "Seeked to")
[ "${seeks:-0}" -gt 0 ] && say "PASS a sideways slide seeks ($seeks seeks)" || say "FAIL a sideways slide did not seek"

# Pause with the big button (controls show after the slide), so the screen can be read, and the place stays mid-video.
tap $((WD / 2)) $((HT / 2)); settle 1
if has_soon player_paused "=Play"; then say "PASS the big button pauses"; else
    tap $((WD / 2)) $((HT * 2 / 3)); settle 1; tap $((WD / 2)) $((HT / 2)); settle 1
    has_soon player_paused "=Play" && say "PASS the big button pauses (second try)" || say "FAIL could not pause (player_paused.png)"
fi
if has player_paused "Joybot: share"; then say "PASS Joybot sits on the player"; else say "FAIL no Joybot on the player (player_paused.png)"; fi
if has player_paused "Back 10 seconds" && has player_paused "Forward 10 seconds"; then say "PASS skip buttons either side of play"; else say "FAIL skip buttons missing (player_paused.png)"; fi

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
# Leave it well past the start (the slides above can end near 0 s; Start over shows from 3 s on): paused, skip +10 s.
dump player_place >/dev/null 2>&1
if has player_place "=Play"; then tap_text "Forward 10 seconds"; settle 2; else echo "not paused before Back"; fi
key 4; settle 3
case "$(front)" in *ui.player.PlayerActivity*) say "FAIL Back did not close the player" ;; *) say "PASS Back closes the player" ;; esac
adb logcat -d -s PlayerActivity:* PlayerHolder:I 2>/dev/null | grep -v "frame rendered" | tail -25 | sed "s/^/before reopening: /"
adb logcat -c
open_player 1
shot player_resume
if adb logcat -d -s PlayerActivity:* 2>/dev/null | grep -q "with Start over" || has player_resume "Start over"; then say "PASS reopening carries on, with Start over"; else say "FAIL no Start over on reopening (player_resume.png)"; fi

# A swipe down from the top closes (no top bar).
swipe $((WD / 2)) $((HT / 20)) $((WD / 2)) $((HT / 2)) 300; settle 3
case "$(front)" in *ui.player.PlayerActivity*) say "FAIL a swipe down from the top did not close the player" ;; *) say "PASS a swipe down from the top closes" ;; esac

adb logcat -d -b crash | tail -20
adb logcat -d -b crash | grep -q "com.fadcam" && say "FAIL a crash was logged (see log)" || say "PASS no crash"
adb shell rm -f "/sdcard/Android/data/$PKG/files/FadCam/Camera/$NAME" "$MOV" /sdcard/rebrec_take.mp4
key 3
