# PTK-1 (owner 12-17): the Joybot player toolkit. A real Joy Creator folder holds a test video (8 s, 640x360, a tone
# with a silent stretch at 3-5 s). From our player, never opening Studio:
#   E1 Joybot's "Remove the silences" shows a slider card; Do it makes "TESTPTK - no silences.mp4", shorter.
#   E2 the player's own strip (scissors button): "Turn right" makes a turned copy (360x640) at once.
#   E3 the strip's flag "Delete after here" trims at the playhead; that is the third edit, so Joybot opens and offers
#      to tidy in the owner's words; "Keep original + final" moves the two in-between copies to Recently deleted.
#   E4 Joybot's looks: Black & white shows a slider; dragging it steps the chat aside (SoloView); Do it makes a copy
#      with no colour; Undo moves that copy to Recently deleted and the player goes back.
#   E5 Clean my voice: one tap, the Clean-up "Do it all" bake, a copy with picture and sound.
# The x86 emulator build carries no FFmpeg (app/build.gradle.kts leaves x86 native libraries out), so here every tool
# is checked up to the editor (the right tool, values and playhead reach PlayerEdits, a refusal is said, no crash);
# the copies themselves are proven on a phone (tools/phone-checks/ptk_player_tools_queue.ps1). Where FFmpeg is there,
# every copy is checked as below. Every copy sits beside the original; the original's bytes never change. Results are read from the folder (ffprobe on
# the copies) and the app's log, since a playing video keeps the screen reader from reading the player.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/lib_app.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "PTK: $PASSN passed, $FAILN failed"; adb logcat -d -s QuickEditRunner:* PlayerEdits:* PlayerChatTools:* SoloView:* ChatSlider:* LibraryEditCopies:* MediaProbe:* > "$OUT/ptk_log.txt" 2>&1; adb shell am force-stop "$PKG"; [ "$FAILN" = 0 ]; exit $?; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3 4; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
log_has() { adb logcat -d -s "$1" | grep -q -- "$2"; }
# wait_log <tag> <words> [seconds]: until the app's log says it
wait_log() { local i; for i in $(seq 1 "${3:-90}"); do log_has "$1" "$2" && return 0; device_alive || dead_device "wait_log $2"; sleep 1; done; echo "TIMEOUT log $1: $2"; return 1; }
ls_folder() { adb shell "ls $FOLDER" | tr -d '\r'; }
dur() { ffprobe -v error -show_entries format=duration -of csv=p=0 "$1" 2>/dev/null | head -1; }
dims() { ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0:s=x "$1" 2>/dev/null | head -1; }
pull() { rm -f "/tmp/$2"; ADB_TIMEOUT=60 adb pull "$FOLDER/$1" "/tmp/$2" >/dev/null 2>&1; [ -s "/tmp/$2" ]; }
for p in POST_NOTIFICATIONS READ_MEDIA_VIDEO READ_MEDIA_AUDIO READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); WD=${W%x*}; HT=${W#*x}
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1); DEN=${DEN:-420}

# ── the test video, in a real Joy Creator folder ───────────────────────────────────────────────────────────────────
ffmpeg -v error -y -f lavfi -i testsrc2=s=640x360:r=30:d=8 \
    -f lavfi -i "sine=f=440:d=8,volume='if(between(t,3,5),0,1)':eval=frame" \
    -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest /tmp/TESTPTK.mp4
echo "test video: $(stat -c %s /tmp/TESTPTK.mp4) bytes, $(dur /tmp/TESTPTK.mp4) s"
adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2
adb push /tmp/TESTPTK.mp4 "$FOLDER/TESTPTK.mp4" >/dev/null
SRC_SUM=$(adb shell md5sum "$FOLDER/TESTPTK.mp4" | cut -d' ' -f1)
echo "source md5 $SRC_SUM"

# ── open it from the Library in our player ─────────────────────────────────────────────────────────────────────────
adb logcat -c
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library >/dev/null 2>&1; settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
wait_for "TESTPTK" 30 && tap_text "TESTPTK" >/dev/null
settle 6
if ! front | grep -q "ui.player.PlayerActivity"; then
    echo "the Library did not open it ($(front)): opening the file straight"
    adb shell su 0 am start -W -n "$PKG/com.fadcam.ui.player.PlayerActivity" -d "file://$FOLDER/TESTPTK.mp4" \
        --es item_display_name TESTPTK.mp4 >/dev/null 2>&1; settle 5
fi
shot player_open
front | grep -q "ui.player.PlayerActivity" && result "the test video plays in our player" 1 || result "the test video plays in our player ($(front))" 0

# pause: a tap shows the controls, the big button in the middle pauses (a playing video cannot be read)
pause_player() {
    local i
    for i in 1 2 3; do
        has "pause_$i" "=Play" && return 0
        tap $((WD / 2)) $((HT * 2 / 3)); settle 1
        tap $((WD / 2)) $((HT / 2)); settle 2
    done
    has pause_last "=Play"
}
joybot() {
    tap_text "Joybot: share" >/dev/null || { tap $((40 * DEN / 160)) $((HT - 108 * DEN / 160)); }
    settle 6
}
# Joybot's buttons sit in one sideways row: slide it until a label shows
reveal() {
    local i y
    for i in 1 2 3 4 5 6 7 8; do
        [ "$(count "reveal_$i" "=$1" 2>/dev/null)" != "0" ] && return 0
        y=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 -E "^(Clean my voice|Share|Keep original) \|" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2+$4)/2)}')
        swipe $((WD * 85 / 100)) "${y:-$((HT * 88 / 100))}" $((WD * 15 / 100)) "${y:-$((HT * 88 / 100))}" 400; settle 1
    done
    return 1
}
NOFF=0
# outcome <id> <seconds>: 0 = a copy was made, 1 = it failed, 2 = no FFmpeg on this device (x86 emulator)
outcome() {
    local i l
    for i in $(seq 1 "$2"); do
        l=$(adb logcat -d -s QuickEditRunner:* | tr -d '\r')
        echo "$l" | grep -q "$1 made " && return 0
        if echo "$l" | grep -q "$1 failed"; then
            echo "$l" | grep -q "FFmpegKit failed to start" && { NOFF=1; return 2; }
            return 1
        fi
        sleep 1
    done
    return 1
}
reached() { adb logcat -d -s PlayerEdits:I | tr -d '\r' | grep "quick edit $1 " | tail -1; }
newest() { adb logcat -d -s QuickEditRunner:I | tr -d '\r' | grep "$1 made " | tail -1 | sed -E "s/.*$1 made (.*) in [0-9]+ ms.*/\1/"; }
base() { basename "$1"; }

settle 2
pause_player || echo "could not pause"
shot paused

# ── E1: Joybot's "Remove the silences": a slider card, then Do it ─────────────────────────────────────────────────
joybot
shot chat_open
dump chat_open >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
has chat_open "=Clean my voice" && has chat_open "Delete before here" && result "Joybot's first row serves the quick edits" 1 \
    || result "Joybot's first row serves the quick edits (chat_open)" 0
reveal "Remove the silences" && tap_text "=Remove the silences" >/dev/null; settle 4
shot silences_card
has_soon silences_card "How much" && result "a tool with a value shows a slider in the chat (Remove the silences)" 1 \
    || result "a tool with a value shows a slider in the chat" 0
tap_text "=Do it" >/dev/null; settle 2
outcome silences 120; O=$?
log_has ChatSlider "do it: player_edit_silences" && result "Do it runs the tool with the slider's value ($(adb logcat -d -s ChatSlider:I | grep -o '{.*}' | tail -1))" 1 || result "Do it runs the tool" 0
[ -n "$(reached silences)" ] && result "the edit reaches the player's editor: $(reached silences | sed 's/.*quick edit //')" 1 || result "the edit reaches the player's editor" 0
E1=$(newest silences); echo "E1: $E1 (outcome $O)"
if [ $O = 2 ]; then echo "no FFmpeg here: the copy is the phone run's to prove"
elif [ -n "$E1" ] && pull "$(base "$E1")" e1.mp4; then
    D1=$(dur /tmp/e1.mp4); echo "no silences: $D1 s"
    awk -v d="$D1" 'BEGIN{exit !(d > 4 && d < 7.6)}' && result "E1: the silences closed up ($D1 s of 8 s)" 1 || result "E1: the silences closed up ($D1 s)" 0
    [ "$(base "$E1")" = "TESTPTK - no silences.mp4" ] && result "E1: the copy is named \"TESTPTK - no silences.mp4\", beside the original" 1 \
        || result "E1: copy name ($(base "$E1"))" 0
else result "E1: a silences copy was made" 0; fi
key 4; settle 3                                       # back to the player

# ── E2: the strip's "Turn right" (one tap) ────────────────────────────────────────────────────────────────────────
[ $NOFF = 1 ] || { adb logcat -d -s PlayerActivity:I | grep -q "follows" && result "the player moved on to the new copy" 1 || result "the player moved on to the new copy" 0; }
pause_player
tap_text "Quick edits: each one makes a new copy" >/dev/null; settle 2
shot strip
has strip "Hide the quick edits" && has strip "Delete after here" && result "the scissors open the player's strip of quick edits" 1 \
    || result "the scissors open the player's strip of quick edits (strip)" 0
# the strip is one sideways row: slide it until a label shows
strip_reveal() {
    local i y
    for i in 1 2 3 4 5 6 7 8; do
        [ "$(count "strip_$i" "$1" 2>/dev/null)" != "0" ] && return 0
        y=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "^Clean my voice |\|^Delete after here |" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2+$4)/2)}')
        swipe $((WD * 85 / 100)) "${y:-$((HT * 90 / 100))}" $((WD * 15 / 100)) "${y:-$((HT * 90 / 100))}" 400; settle 1
    done
    return 1
}
strip_reveal "Turn right" && tap_text "Turn right" >/dev/null; settle 2
outcome turn_right 120; O=$?
[ -n "$(reached turn_right)" ] && result "the strip's Turn right goes at once, no questions" 1 || result "the strip's Turn right goes at once" 0
E2=$(newest turn_right); echo "E2: $E2 (outcome $O)"
if [ $O = 2 ]; then :
elif [ -n "$E2" ] && pull "$(base "$E2")" e2.mp4; then
    [ "$(dims /tmp/e2.mp4)" = "360x640" ] && result "E2: a quarter turn right makes it upright (360x640)" 1 || result "E2: turned size ($(dims /tmp/e2.mp4))" 0
else result "E2: a turned copy was made" 0; fi

# ── E3: the flag "Delete after here" at the playhead, and the offer to tidy ───────────────────────────────────────
settle 3
pause_player
dump strip2 >/dev/null
has strip2 "Hide the quick edits" || tap_text "Quick edits: each one makes a new copy" >/dev/null
settle 1
strip_reveal "Delete after here" && tap_text "Delete after here" >/dev/null; settle 2
outcome cut_after 120; O=$?
AT=$(reached cut_after | grep -o "at [0-9.]* s" | grep -o "[0-9.]*")
echo "$(reached cut_after)" | grep -q "{}" && [ -n "$AT" ] && result "the strip's flag cuts at the playhead at once, no slider ($AT s)" 1 \
    || result "the strip's flag cuts at the playhead at once ($(reached cut_after))" 0
E3=$(newest cut_after); echo "E3: $E3 (outcome $O)"
if [ $O = 2 ]; then :
elif [ -n "$E3" ] && pull "$(base "$E3")" e3.mp4; then
    D3=$(dur /tmp/e3.mp4); echo "trimmed at ${AT:-?} s -> $D3 s"
    awk -v d="$D3" -v a="${AT:-0}" 'BEGIN{exit !(a > 0.1 && d > a - 0.6 && d < a + 0.6)}' \
        && result "E3: delete after here keeps up to the playhead ($AT s -> $D3 s)" 1 || result "E3: trim at the playhead ($AT s -> $D3 s)" 0
else result "E3: a trimmed copy was made" 0; fi
if [ $NOFF = 0 ]; then
settle 6
shot offer
case "$(front)" in *ChatAssistantActivity*|*PlayerActivity*) : ;; esac
has_soon offer "We've worked on this a while" && result "after three edits Joybot offers to tidy, in the owner's words" 1 \
    || result "after three edits Joybot offers to tidy (offer.png)" 0
has offer "=Only the final" && has offer "=Don't touch anything" && result "the offer has all three answers" 1 || result "the offer has all three answers" 0
BEFORE=$(ls_folder); echo "$BEFORE"
tap_text "=Keep original + final" >/dev/null; settle 8
AFTER=$(ls_folder); echo "$AFTER"
TRASH=$(adb shell "ls -R $FOLDER/.joycreator/Trash" 2>/dev/null | tr -d '\r'); echo "trash: $TRASH"
if echo "$AFTER" | grep -qxF "TESTPTK.mp4" && echo "$AFTER" | grep -qxF "$(base "$E3")" \
    && ! echo "$AFTER" | grep -qxF "$(base "$E1")" && ! echo "$AFTER" | grep -qxF "$(base "$E2")"; then
    result "keep original + final: the two in-between copies left the folder, original and final stayed" 1
else result "keep original + final (folder: $(echo $AFTER))" 0; fi
echo "$TRASH" | grep -qF "no silences" && result "the in-between copies are in Recently deleted, not gone for good" 1 || result "in-between copies in Recently deleted" 0
else echo "no FFmpeg here: the offer to tidy needs real copies (EditTrail is JVM-tested; the phone run makes copies)"; fi

# ── E4: looks: a slider that steps the chat aside, Do it, then Undo ───────────────────────────────────────────────
front | grep -q ChatAssistantActivity || joybot
settle 2
reveal "Black & white, looks…" && tap_text "Black & white, looks" >/dev/null; settle 3
tap_text "=Black & white" >/dev/null; settle 4
shot bw_card
has_soon bw_card "How strong" && result "Black & white shows its strength slider" 1 || result "Black & white shows its strength slider (bw_card)" 0
BAR=$(python3 - <<'PY'
import re
s = open("/tmp/ui.xml", encoding="utf-8").read()
for n in re.findall(r"<node [^>]*>", s):
    if 'class="android.widget.SeekBar"' in n:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b: print(*b.groups())
PY
)
BAR=$(echo "$BAR" | tail -1)
echo "slider at: $BAR"
if [ -n "$BAR" ]; then
    set -- $BAR; BY=$(( ($2 + $4) / 2 )); BX0=$(( $3 - 30 )); BX1=$(( $1 + ($3 - $1) * 6 / 10 ))
    adb shell input swipe "$BX0" "$BY" "$BX1" "$BY" 3000 &
    sleep 1.6; shot bw_dragging; wait
fi
settle 1
log_has SoloView "stepped aside" && log_has SoloView "back:" && result "dragging the slider steps the chat aside, then it comes back" 1 \
    || result "dragging the slider steps the chat aside" 0
tap_text "=Do it" >/dev/null; settle 2
outcome look_bw 120; O=$?
echo "$(reached look_bw)" | grep -q "amount=" && result "Black & white goes with the dragged strength ($(reached look_bw | grep -o '{[^}]*}'))" 1 || result "Black & white reaches the editor with its strength" 0
E4=$(newest look_bw); echo "E4: $E4 (outcome $O)"
if [ $O = 2 ]; then
    has_soon bw_said "can't run the video tools" && result "a failed edit is said in the chat (no crash)" 1 || result "a failed edit is said in the chat" 0
elif [ -n "$E4" ] && pull "$(base "$E4")" e4.mp4; then
    SAT=$(ffmpeg -v error -i /tmp/e4.mp4 -vf signalstats,metadata=print:key=lavfi.signalstats.SATAVG:file=- -frames:v 5 -f null - 2>/dev/null | grep -o "SATAVG=[0-9.]*" | tail -1 | cut -d= -f2)
    echo "colour left: ${SAT:-?}"
    awk -v s="${SAT:-99}" 'BEGIN{exit !(s < 20)}' && result "E4: the B&W copy has little colour left (saturation $SAT at 60%)" 1 || result "E4: B&W saturation ($SAT)" 0
else result "E4: a B&W copy was made" 0; fi
if [ $NOFF = 0 ]; then
settle 3
reveal "Undo" && tap_text "=Undo" >/dev/null; settle 8
if [ -z "$E4" ]; then result "E4: Undo (no copy to take back)" 0
elif ls_folder | grep -qxF "$(base "$E4")"; then result "E4: Undo moved the B&W copy to Recently deleted" 0
else result "E4: Undo moved the B&W copy to Recently deleted" 1; fi
fi

# ── E5: Clean my voice (one tap) ──────────────────────────────────────────────────────────────────────────────────
front | grep -q ChatAssistantActivity || joybot
reveal "Clean my voice" && tap_text "=Clean my voice" >/dev/null; settle 2
outcome clean_voice 420; O=$?
[ -n "$(reached clean_voice)" ] && result "Clean my voice goes in one tap" 1 || result "Clean my voice goes in one tap" 0
E5=$(newest clean_voice); echo "E5: $E5 (outcome $O)"
if [ $O = 2 ]; then :
elif [ -n "$E5" ] && pull "$(base "$E5")" e5.mp4; then
    S=$(ffprobe -v error -show_entries stream=codec_type -of csv=p=0 /tmp/e5.mp4 | sort | tr '\n' ' ')
    echo "$S" | grep -q audio && echo "$S" | grep -q video && result "E5: Clean my voice made a copy with the picture and the cleaned sound" 1 \
        || result "E5: clean voice copy streams ($S)" 0
else result "E5: a cleaned copy was made" 0; fi

# ── the original never changed ────────────────────────────────────────────────────────────────────────────────────
[ "$(adb shell md5sum "$FOLDER/TESTPTK.mp4" | cut -d' ' -f1)" = "$SRC_SUM" ] && result "the original's bytes never changed" 1 || result "the original's bytes never changed" 0
adb logcat -d -b crash | grep -q "com.fadcam" && result "no crash" 0 || result "no crash" 1
adb logcat -d -s QuickEditRunner:* | tail -20
adb shell "rm -rf $FOLDER/TESTPTK*"
finish
