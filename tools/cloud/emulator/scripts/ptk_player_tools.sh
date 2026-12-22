# PTK-1 (owner 12-17), PTK-r (12-18: an edit is a step of the file's recipe, nothing written beside the original).
# A real Joy Creator folder holds a test video (8 s, 640x360, a tone with a silent stretch at 3-5 s). From our player,
# never opening Studio:
#   E1 Joybot's "Remove the silences" shows a slider card; Do it puts it on the recipe.
#   E2 the player's own strip (scissors button): "Turn right" goes at once.
#   E3 the strip's flag "Delete after here" trims at the playhead, no slider.
#   E4 Joybot's looks: Black & white shows a slider; dragging it steps the chat aside (SoloView); Do it adds it;
#      Undo takes it off.
#   E5 Clean my voice: one tap.
# The x86 emulator build carries no FFmpeg (app/build.gradle.kts leaves x86 native libraries out), so here every tool
# is checked up to the editor (the right tool, values and playhead reach PlayerEdits, a refusal is said, no crash);
# the renders, Save as new and the offer to tidy are proven on a phone (QuickEditBenchActivity through
# tools/phone-checks/ptk_bench_queue.ps1). Where FFmpeg is there, each edit must go on the recipe with nothing written
# beside the original. The original's bytes never change. Results are read from the folder and the app's log, since a
# playing video keeps the screen reader from reading the player.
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
    for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
        [ "$(count "reveal_$i" "=$1" 2>/dev/null)" != "0" ] && return 0
        y=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 -E "^(Clean my voice|Share|Keep original) \|" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2+$4)/2)}')
        swipe $((WD * 85 / 100)) "${y:-$((HT * 88 / 100))}" $((WD * 15 / 100)) "${y:-$((HT * 88 / 100))}" 400; settle 1
    done
    return 1
}
# the newest card's button: older cards stay above it in the chat, faded
tap_newest() { dump newest >/dev/null; tap_text "$1" $(( $(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1") - 1 )) >/dev/null; }
NOFF=0
# outcome <id> <seconds>: 0 = the edit went on the recipe, 1 = it failed, 2 = no FFmpeg on this device (x86 emulator)
outcome() {
    local i l
    for i in $(seq 1 "$2"); do
        l=$(adb logcat -d -s QuickEditRunner:* | tr -d '\r')
        echo "$l" | grep -q " $1 on .* steps) in " && return 0
        if echo "$l" | grep -q "$1 failed"; then
            echo "$l" | grep -q "FFmpegKit failed to start" && { NOFF=1; return 2; }
            return 1
        fi
        sleep 1
    done
    return 1
}
reached() { adb logcat -d -s PlayerEdits:I | tr -d '\r' | grep "quick edit $1 " | tail -1; }
# PTK-r (12-18): an edit is a step of the file's recipe; nothing is written beside the original
nocopy() { [ "$(ls_folder | grep -c '^TESTPTK')" = "1" ]; }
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
if [ $O = 2 ]; then echo "no FFmpeg here: the render is the phone bench's to prove"
elif [ $O = 0 ]; then nocopy && result "E1: the silences went on the recipe, nothing written beside the original" 1 || result "E1: nothing written ($(ls_folder | tr '\n' ' '))" 0
else result "E1: the silences went on the recipe" 0; fi
key 4; settle 3                                       # back to the player

# ── E2: the strip's "Turn right" (one tap) ────────────────────────────────────────────────────────────────────────
pause_player
tap_text "Quick edits: the original is never changed" >/dev/null; settle 2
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
if [ $O = 2 ]; then :
elif [ $O = 0 ]; then nocopy && result "E2: Turn right went on the recipe, nothing written" 1 || result "E2: nothing written" 0
else result "E2: Turn right went on the recipe" 0; fi

# ── E3: the flag "Delete after here" at the playhead, and the offer to tidy ───────────────────────────────────────
settle 3
pause_player
dump strip2 >/dev/null
has strip2 "Hide the quick edits" || tap_text "Quick edits: the original is never changed" >/dev/null
settle 1
# back to the strip's start first: the flags are its first buttons
for _ in 1 2 3; do swipe $((WD * 15 / 100)) $((HT * 907 / 1000)) $((WD * 85 / 100)) $((HT * 907 / 1000)) 300; settle 1; done
strip_reveal "Delete after here" && tap_text "Delete after here" >/dev/null; settle 2
outcome cut_after 120; O=$?
AT=$(reached cut_after | grep -o "at [0-9.]* s" | grep -o "[0-9.]*")
echo "$(reached cut_after)" | grep -q "{}" && [ -n "$AT" ] && result "the strip's flag cuts at the playhead at once, no slider ($AT s)" 1 \
    || result "the strip's flag cuts at the playhead at once ($(reached cut_after))" 0
if [ $O = 2 ]; then :
elif [ $O = 0 ]; then nocopy && result "E3: the trim went on the recipe, nothing written" 1 || result "E3: nothing written" 0
else result "E3: the trim went on the recipe" 0; fi
# the offer to tidy now follows three "Save as new video" files (the phone bench proves it; EditTrail is JVM-tested)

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
if [ $O = 2 ]; then
    has_soon bw_said "can't run the video tools" && result "a failed edit is said in the chat (no crash)" 1 || result "a failed edit is said in the chat" 0
elif [ $O = 0 ]; then nocopy && result "E4: Black & white went on the recipe, nothing written" 1 || result "E4: nothing written" 0
else result "E4: Black & white went on the recipe" 0; fi
if [ $NOFF = 0 ]; then
settle 3
reveal "Undo" && tap_text "=Undo" >/dev/null; settle 8
log_has QuickEditRunner "undo on " && result "E4: Undo took the edit off the recipe" 1 || result "E4: Undo took the edit off the recipe" 0
fi

# ── E5: Clean my voice (one tap) ──────────────────────────────────────────────────────────────────────────────────
front | grep -q ChatAssistantActivity || joybot
reveal "Clean my voice" && tap_text "=Clean my voice" >/dev/null; settle 2
outcome clean_voice 420; O=$?
[ -n "$(reached clean_voice)" ] && result "Clean my voice goes in one tap" 1 || result "Clean my voice goes in one tap" 0
if [ $O = 2 ]; then :
elif [ $O = 0 ]; then nocopy && result "E5: Clean my voice went on the recipe, nothing written" 1 || result "E5: nothing written" 0
else result "E5: Clean my voice went on the recipe" 0; fi

# ── E7: the music look card: every MusicScape look by its picture (before the title card, whose 35 looks are slow here)
echo "app memory limit: $(adb shell getprop dalvik.vm.heapgrowthlimit) / $(adb shell getprop dalvik.vm.heapsize)"
# Joybot's row back to its first buttons
row_home() { for _ in 1 2 3 4 5 6; do swipe $((WD * 25 / 100)) $((HT * 88 / 100)) $((WD * 90 / 100)) $((HT * 88 / 100)) 250; done; settle 1; }
front | grep -q ChatAssistantActivity || joybot
settle 3
for _ in 1 2 3; do
    row_home; reveal "Black & white, looks…" && tap_text "=Black & white, looks…" >/dev/null; settle 4
    adb logcat -d -s PlayerChatTools:* | tail -1 | grep -q "GROUP looks" && break
done
reveal "Music look" && tap_text "=Music look" >/dev/null; settle 20           # the looks' pictures are drawn one after another
shot music_look_card
has_soon music_look_card "How strong" && has music_look_card "=None" && result "the music look card shows the MusicScape looks" 1 || result "the music look card shows the MusicScape looks" 0
dump music_look_card >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | tail -30
tap_newest "=Never mind"; settle 3

# ── E6: the title card: a box to type in, a logo button, TitleScreen looks by their pictures ──────────────────────
front | grep -q ChatAssistantActivity || joybot
settle 3
row_home
TL=$(grep -o 'TITLE, "[^"]*"' app/src/main/java/com/fadcam/ui/player/edit/QuickEdits.java | head -1 | cut -d'"' -f2)
echo "title button: $TL"
reveal "Captions, title, blur…" && tap_text "=Captions, title, blur…" >/dev/null; settle 3
reveal "$TL" && tap_text "=$TL" >/dev/null; settle 6
shot title_card
has_soon title_card "How long" ; dump title_card >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | tail -40
has title_card "Choose a logo or picture" && result "the title card asks for words, a logo and a look" 1 || result "the title card asks for words, a logo and a look" 0
tap_newest "=Do it"; settle 1
[ -z "$(reached title)" ] && result "Do it with nothing typed keeps the card" 1 || result "Do it with nothing typed keeps the card" 0
python3 - > /tmp/box <<'PY'
import re
for n in re.findall(r"<node [^>]*>", open("/tmp/ui.xml", encoding="utf-8").read()):
    if 'class="android.widget.EditText"' in n and ("title" in n.lower() or "words" in n.lower()):
        x0, y0, x1, y1 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
echo "title box: $(cat /tmp/box)"
if [ -s /tmp/box ]; then tap $(cat /tmp/box); settle 2; adb shell input text "Our%sday"; settle 1; shot title_typed; key 4; settle 2; fi
front | grep -q ChatAssistantActivity || joybot
# reading the screen can fail while the looks' pictures are being drawn: press until it is taken
for _ in 1 2 3 4; do tap_newest "=Do it"; settle 4; [ -n "$(reached title)" ] && break; done
shot title_said
[ -n "$(reached title)" ] && result "the typed title reaches the editor: $(reached title | sed 's/.*quick edit //')" 1 || result "the typed title reaches the editor" 0
# ── the original never changed ────────────────────────────────────────────────────────────────────────────────────
[ "$(adb shell md5sum "$FOLDER/TESTPTK.mp4" | cut -d' ' -f1)" = "$SRC_SUM" ] && result "the original's bytes never changed" 1 || result "the original's bytes never changed" 0
adb logcat -d -b crash | grep -q "com.fadcam" && result "no crash" 0 || result "no crash" 1
adb logcat -d -s QuickEditRunner:* | tail -20
adb shell "rm -rf $FOLDER/TESTPTK*"
finish
