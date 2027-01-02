# DOC-1d/e/q: Capture's teleprompter. Named capture_* so emulator.yml turns the emulated camera on.
# Checks (PASS/FAIL/LOOK lines in result.txt):
#   - Camera mode has the teleprompter button; it opens the script picker over the Joy Creator folder's documents;
#     the chosen script's words show (the view's description and the engine's layout line in logcat).
#   - Its controls are there (start, faster, slower, top, look sheet) and the speed strip; the Paper look applies.
#   - Auto-scroll moves the words; injected keys change speed (volume up), jump (page down), start/stop (media).
#   - A finger fling on the words sets the speed; the strip's knob sets it; long-press-drag moves the strip.
#   - Taps on the picture outside the words still focus (E3); a tap on the words does not.
#   - A take recorded with the prompter open has NO prompter pixels: the Paper colour's share in the take's frames
#     (debug PrompterFrameProbe, MediaMetadataRetriever; within 6 per channel, so no neutral grey or white counts)
#     against the same probe on a screenshot taken during the take (the positive control: it must find the words).
#   - DOC-1f: the switch flips to the top ticker (one line) and back, keeping the same word at the reading point.
#   - DOC-1g: Rehearse rolls the words (after the 3-2-1) with no take; a take rolls them after the 3-2-1.
#   - Owner addition: long-press-drag moves the strip outside the picture (anywhere on screen), remembered.
#   - H2: Screen mode shows the prompter; record asks first with the glass card; Hide closes it (the system consent that
#     follows is declined with Back, never tapped); Audio mode hides it; back in Camera it shows again; no crash.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
count() { dump "$1" >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2"; }
has() { [ "$(count "$1" "$2")" != "0" ]; }
has_soon() { local i; for i in 1 2 3; do has "$1" "$2" && return 0; sleep 2; done; return 1; }
# at <dump> <needle>: tap the centre of the first match in a saved dump (the screen may be moving now)
box() { python3 "$HERE_LIB/uia.py" list "$OUT/ui_$1.xml" 2>/dev/null | grep -m1 -F "$2" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),'; }
at() { local b; b=$(box "$1" "$2"); [ -n "$b" ] || return 1; set -- $b; tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); }
plog() { adb logcat -d -s Prompter:I 2>/dev/null | tr -d '\r'; }
PROBE="$PKG/com.fadcam.ui.capture.prompter.PrompterFrameProbe"
probe() {   # probe <path> -> "max tile" share of the Paper colour
    adb logcat -c
    adb shell am broadcast -n "$PROBE" -e path "'$1'" -e colour F6F1E7 --ei tol 6 >/dev/null 2>&1
    local i; for i in 1 2 3 4 5 6 7 8 9 10; do
        adb logcat -d -s PrompterProbe:I | grep -q "done path" && break; sleep 2
    done
    adb logcat -d -s PrompterProbe:I | tr -d '\r' | tee -a "$OUT/probe.txt" >&2
    adb logcat -d -s PrompterProbe:I | tr -d '\r' | grep "done path" | tail -1 | sed -n 's/.*max tile=\([0-9.E-]*\).*/\1/p'
}

for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done

# A Joy Creator folder with a script in it.
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
{
    printf '# Prompter test\n\nGood morning. This is the **teleprompter** reading a script from the Joy Creator folder.\n\n'
    for i in $(seq 1 40); do printf 'Line %d of the script: the words roll up past the reading line while the camera records.\n\n' "$i"; done
    printf '## The end\n\nThanks for watching.\n'
} > /tmp/zzPROMPTER.md
adb push /tmp/zzPROMPTER.md "$F/zzPROMPTER.md" >/dev/null

open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8; }
dismiss() { for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done; }
open_capture; dismiss
tap_text "Record with the camera" >/dev/null 2>&1; settle 2
tap_text "Hide the picture" >/dev/null 2>&1; settle 3      # a still screen can be read; Joybot sleeps on it
adb logcat -c

# 1. The button and the picker.
if has_soon pr_closed "Show the teleprompter"; then say "PASS Camera mode has the teleprompter button"; else say "FAIL no teleprompter button (pr_closed.png)"; fi
shot pr_closed
tap_text "Show the teleprompter" >/dev/null; settle 4
shot pr_picker
if has_soon pr_picker "zzPROMPTER.md"; then say "PASS the picker lists the Joy folder's script"; else say "FAIL the script is not in the picker (pr_picker.png)"; fi
has pr_picker "New script" && say "PASS the picker offers New script" || say "FAIL no New script in the picker"
tap_text "zzPROMPTER.md" >/dev/null; settle 5
shot pr_open
plog | tail -20
if plog | grep -q "script zzPROMPTER.md chars=" && plog | grep -q "shown look=.* lines=[1-9]"; then
    say "PASS the chosen script is read and laid out ($(plog | grep -m1 -o 'lines=[0-9]*'))"
else say "FAIL the script did not load (logcat Prompter)"; fi
if has_soon pr_open "Teleprompter: # Prompter test"; then say "PASS the words show (the view says the script's first words)"; else say "FAIL the words view is not showing (pr_open.png)"; fi

# 2. Controls, strip, look.
ok=1; for d in "Start scrolling" "=Faster" "=Slower" "Back to the top" "Look, size and mirror" "Hide the teleprompter" "Choose the script" \
        "Show the words as a column" "Show the words as a ticker" "Rehearse: roll the words"; do
    has pr_open "$d" || { ok=0; echo "missing: $d"; }; done
[ $ok = 1 ] && say "PASS the controls are there (start, faster, slower, top, look, hide, script, column/ticker, rehearse)" || say "FAIL a control is missing (pr_open.png)"
if has pr_open "Speed: drag left or right"; then say "PASS the speed strip is there"; else say "FAIL no speed strip (pr_open.png)"; fi
# Owner, 1-1: the face is seen through the words, they fade in from the bottom, the speed lies below them. For the eye, over
# the live picture, in both shapes; the places come from the still screen above.
spot() { local b; b=$(box pr_open "$1"); set -- $b; [ $# = 4 ] && echo "$((($1 + $3) / 2)) $((($2 + $4) / 2))"; }
WO=$(box pr_open "Teleprompter: # Prompter test"); SO=$(box pr_open "Speed: drag left or right")
PO=$(python3 "$HERE_LIB/uia.py" find "$OUT/ui_pr_open.xml" capture_picture | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | head -1 | tr -d '(),')
python3 - "$WO" "$SO" "$PO" <<'PY' | tee -a "$OUT/result.txt"
import sys
w, s, p = [[int(n) for n in a.split()] for a in sys.argv[1:4]]
wide = (w[2] - w[0]) / (p[2] - p[0]); across = (s[2] - s[0]) / (p[2] - p[0])
print(("PASS" if wide > 0.97 else "FAIL") + " the words take the picture's whole width (%.2f)" % wide)
print(("PASS" if s[1] >= w[3] and across > 0.8 else "FAIL") + " the speed lies below the words and across (%.2f; words end %d, speed begins %d)" % (across, w[3], s[1]))
PY
OEYE=$(spot "Show the picture"); OGO=$(spot "Start scrolling"); OTICK=$(spot "Show the words as a ticker"); OCOLS=$(spot "Show the words as a column")
tap $OEYE; settle 5
shot pr_see
tap $OGO; settle 6; shot pr_see_rolling; tap $OGO; settle 1
tap $OTICK; settle 3; shot pr_see_ticker; tap $OCOLS; settle 2
tap $OEYE; settle 3
tap_text "Back to the top" >/dev/null; settle 2
tap_text "Look, size and mirror" >/dev/null; settle 3
shot pr_tune
ok=1; for d in "=Clean dark" "=Paper" "=Big prompter" "=Obsidian-like" "=Typewriter" "Bigger words" "Narrower column" "Mirror the words" \
        "=Clearer" "=More solid" \
        "Count down 3-2-1"; do
    has pr_tune "$d" || { ok=0; echo "missing tune part: $d"; }; done
[ $ok = 1 ] && say "PASS the look sheet: five looks, size, width, mirror, countdown" || say "FAIL the look sheet is missing a part (pr_tune.png)"
tap_text "=Paper" >/dev/null; settle 2
key 4; settle 2; tap $OEYE; settle 5; shot pr_see_paper; tap $OEYE; settle 3
tap_text "Look, size and mirror" >/dev/null; settle 3
# solid from here on: the recorded take is searched for the page's own colour, which a see-through page never has
for i in 1 2 3 4 5 6 7 8; do tap_text "=More solid" >/dev/null; done; settle 1
key 4; settle 2
adb shell "run-as $PKG cat shared_prefs/capture_prompter.xml" 2>/dev/null | grep -q 'backing" value="1.0"' && say "PASS behind the words can be made solid, and is kept" || say "FAIL the page did not become solid"
plog | grep -q "tuned look=paper" && say "PASS the Paper look applies" || say "FAIL the Paper look did not apply"
shot pr_paper
dump pr_paper


# Every place is read now, from this still screen (the picture hidden, the words paused): with the live picture on, the
# screen reader cannot read the screen, so later taps go by these places.
mid() { set -- $1; [ $# = 4 ] && echo "$((($1 + $3) / 2)) $((($2 + $4) / 2))"; }
WB=$(box pr_paper "Teleprompter: # Prompter test"); SB=$(box pr_paper "Speed: drag left or right")
PB=$(python3 "$HERE_LIB/uia.py" find "$OUT/ui_pr_paper.xml" capture_picture | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | head -1 | tr -d '(),')
EYE=$(mid "$(box pr_paper "Show the picture")"); REC=$(mid "$(box pr_paper "Start recording")")
SCR=$(mid "$(box pr_paper "Record the screen")"); AUD=$(mid "$(box pr_paper "Record sound only")")
CAM=$(mid "$(box pr_paper "Record with the camera")")
echo "words [$WB] strip [$SB] picture [$PB] eye [$EYE] record [$REC] modes [$CAM] [$SCR] [$AUD]"
if [ -z "$WB" ] || [ -z "$SB" ] || [ -z "$PB" ] || [ -z "$EYE" ] || [ -z "$REC" ] || [ -z "$SCR" ]; then
    say "FAIL could not read the screen's places (ui_pr_paper.xml); the rest cannot run"; exit 0
fi
set -- $WB; WX=$((($1 + $3) / 2)); WY=$((($2 + $4) / 2)); WBOT=$4
set -- $SB; SX=$((($1 + $3) / 2)); SY=$((($2 + $4) / 2)); SEND=$3
set -- $PB; PX=$(( $1 + ($3 - $1) / 3 )); PY=$(( (WBOT + $4) / 2 )); PBOT=$4
TICK=$(mid "$(box pr_paper "Show the words as a ticker")"); COLS=$(mid "$(box pr_paper "Show the words as a column")")
REH=$(mid "$(box pr_paper "Rehearse: roll the words")")
echo "ticker [$TICK] column [$COLS] rehearse [$REH] picture bottom $PBOT"

# 3. Taps: a tap on the words is not a focus tap; a tap on the picture below them is (E3). The picture must be on.
tap $EYE; settle 4
echo "word tap $WX,$WY  picture tap $PX,$PY"
adb logcat -c
tap $WX $WY; settle 2
if adb logcat -d -s CapturePicture:I | grep -q "focus at"; then say "FAIL a tap on the words reached the picture (focus)"; else say "PASS a tap on the words does not focus the camera"; fi
adb logcat -c
tap $PX $PY; settle 2
if adb logcat -d -s CapturePicture:I | grep -q "focus at"; then say "PASS a tap on the picture outside the words still focuses (E3)"; else say "FAIL the picture's focus tap is lost with the prompter open"; fi

# 4. Auto-scroll.
adb logcat -c
at pr_paper "Start scrolling"; settle 5
S=$(plog | grep -o 'scroll=[0-9]*' | sed 's/scroll=//')
echo "scroll samples: $(echo $S | tr '\n' ' ')"
FIRST=$(echo "$S" | head -1); LAST=$(echo "$S" | tail -1)
if [ -n "$LAST" ] && [ "${LAST:-0}" -gt "${FIRST:-0}" ]; then say "PASS auto-scroll moves the words ($FIRST -> $LAST px)"; else say "FAIL auto-scroll did not move ($FIRST -> $LAST)"; fi
shot pr_scrolling

# 5. Keys from a remote.
adb logcat -c
VOL0=$(adb shell settings get system volume_music_speaker 2>/dev/null | tr -d '\r')
key KEYCODE_VOLUME_UP; settle 1
key KEYCODE_VOLUME_UP; settle 1
VOL1=$(adb shell settings get system volume_music_speaker 2>/dev/null | tr -d '\r')
plog | grep "key " | tee -a "$OUT/keys.txt"
if plog | grep -q "key KEYCODE_VOLUME_UP -> FASTER lps=1.5"; then say "PASS volume up twice: faster, 1.0 -> 1.5 lines/s"; else say "FAIL volume up did not change the speed"; fi
if [ -n "$VOL0" ] && [ "$VOL0" != "null" ] && [ "$VOL0" = "$VOL1" ]; then say "PASS the phone's volume did not change ($VOL0)"; else say "LOOK volume setting not readable here ($VOL0 -> $VOL1)"; fi
key KEYCODE_PAGE_DOWN; settle 1
plog | grep -q "key KEYCODE_PAGE_DOWN -> AHEAD" && say "PASS page down jumps ahead" || say "FAIL page down did nothing"
key KEYCODE_MEDIA_PLAY_PAUSE; settle 1
plog | grep -q "key KEYCODE_MEDIA_PLAY_PAUSE -> PLAY_PAUSE" && plog | grep -q "running=false" && say "PASS media play-pause stops the words" || say "FAIL media play-pause did nothing"
shot pr_keys

# 6. Finger: a fling up the words sets the speed and keeps them going.
adb logcat -c
swipe $WX $((WY + 150)) $WX $((WY - 150)) 120; settle 2
F1=$(plog | grep -o 'fling lps=[-0-9.]*' | tail -1)
[ -n "$F1" ] && plog | grep -q "running=true" && say "PASS a fling on the words sets the speed and runs on ($F1)" || say "FAIL a fling did not set the speed"
key KEYCODE_MEDIA_PAUSE; settle 2

# 7. The strip: its knob sets the speed; long-press then drag moves it.
adb logcat -c
tap $((SEND - 60)) $SY; settle 2
L=$(plog | grep -o 'speed lps=[-0-9.]*' | tail -1 | sed 's/speed lps=//')
echo "strip tap near its right end: lps=$L"
if [ -n "$L" ] && python3 -c "import sys; sys.exit(0 if float('$L') > 4 else 1)"; then say "PASS a tap near the strip's right end sets a fast forward speed ($L)"; else say "FAIL the strip's knob did not set the speed ($L)"; fi
tap $SX $SY; settle 2
L=$(plog | grep -o 'speed lps=[-0-9.]*' | tail -1 | sed 's/speed lps=//')
[ "$L" = "0.0" ] && say "PASS the strip's middle stops" || say "FAIL the middle did not stop ($L)"
# a press that stays inside the touch slop past the long-press time, then drifts: the strip itself moves
adb logcat -c
swipe $SX $SY $((SX - 14)) $SY 1800; settle 2
plog | grep -q "strip moved to" && say "PASS long-press then drag moves the strip ($(plog | grep -o 'strip moved to [0-9.,]*' | tail -1))" || say "FAIL the strip did not move on long-press and drag"
P2=$(adb shell "run-as $PKG cat shared_prefs/capture_prompter.xml" 2>/dev/null | tr -d '\r' | grep -o 'strip_hx" value="[0-9.]*"')
[ -n "$P2" ] && say "PASS the strip's place is remembered ($P2)" || say "FAIL the strip's place is not saved"
shot pr_strip_moved

# 7b. Owner addition: long-press then drag takes the strip outside the picture (anywhere on screen), and back again.
HAS_MOTION=1
adb shell input motionevent CANCEL 1 1 2>&1 | grep -qi "unknown command" && HAS_MOTION=0
drag() {   # drag <x> <y> <to x> <to y>: hold still past the long-press, then move in steps, then let go
    local x=$1 y=$2 tx=$3 ty=$4 i
    adb shell input motionevent DOWN "$x" "$y"; sleep 1.3
    for i in 1 2 3 4 5 6 7 8; do adb shell input motionevent MOVE $((x + (tx - x) * i / 8)) $((y + (ty - y) * i / 8)); done
    adb shell input motionevent UP "$tx" "$ty"; settle 2
}
if [ "$HAS_MOTION" = 0 ]; then say "LOOK input motionevent missing here: the strip's drag outside the picture was not run"
else
    S0X=$((SX - 14)); S0Y=$SY; S1X=$(( (PX + SX) / 2 )); S1Y=$((PBOT + 140))
    adb logcat -c
    drag $S0X $S0Y $S1X $S1Y
    M=$(plog | grep "strip moved to" | tail -1); echo "outside: $M"
    if echo "$M" | grep -q "inPicture=false"; then say "PASS long-press-drag takes the strip outside the picture ($(echo "$M" | grep -o 'centre=[0-9,]*'))"
    else say "FAIL the strip did not leave the picture ($M)"; fi
    P3=$(adb shell "run-as $PKG cat shared_prefs/capture_prompter.xml" 2>/dev/null | tr -d '\r' | grep -o 'strip_hy" value="[0-9.]*"')
    [ -n "$P3" ] && say "PASS the place outside the picture is remembered ($P3)" || say "FAIL the strip's new place is not saved"
    shot pr_strip_outside
    # back where it was, so the later taps are not covered: its middle on screen = the logged centre + the window's offset
    set -- $PB; OFFY=$(( $2 - $(echo "$M" | sed -n 's/.*picture=[0-9]*,\([0-9]*\).*/\1/p') ))
    CX=$(echo "$M" | sed -n 's/.*centre=\([0-9]*\),.*/\1/p'); CY=$(( $(echo "$M" | sed -n 's/.*centre=[0-9]*,\([0-9]*\).*/\1/p') + OFFY ))
    adb logcat -c
    drag $CX $CY $S0X $S0Y
    plog | grep "strip moved to" | tail -1 | grep -q "inPicture=true" && say "PASS and back onto the picture" || say "FAIL the strip did not come back ($(plog | grep 'strip moved to' | tail -1))"
fi

# 7c. DOC-1f: the switch flips to the top ticker and back; the same word stays at the reading point.
adb logcat -c
tap $TICK; settle 3
shot pr_ticker
tap $COLS; settle 3
shot pr_column_again
plog | grep -E "shape |fit shape" | tee -a "$OUT/shapes.txt"
W0=$(plog | grep -m1 -o "shape COLUMN at word [0-9]*" | grep -o '[0-9]*$')
W1=$(plog | grep -o "shape TICKER now at word [0-9]*" | tail -1 | grep -o '[0-9]*$')
W2=$(plog | grep -o "shape COLUMN now at word [0-9]*" | tail -1 | grep -o '[0-9]*$')
H1=$(plog | grep -o "fit shape=TICKER height=[0-9]*" | tail -1 | grep -o '[0-9]*$')
H2=$(plog | grep -o "fit shape=COLUMN height=[0-9]*" | tail -1 | grep -o '[0-9]*$')
echo "words: column $W0 -> ticker $W1 -> column $W2; heights ticker $H1 column $H2"
if [ -n "$W0" ] && [ "$W0" = "$W1" ]; then say "PASS the ticker opens on the column's word (word $W0: $(plog | grep -m1 -o 'shape COLUMN at word [0-9]* ([^)]*)' | sed 's/.*(//;s/)//'))"
else say "FAIL the ticker lost the word (column $W0, ticker $W1)"; fi
if [ -n "$W2" ] && [ "$W2" = "$W0" ]; then say "PASS back in the column the same word is on the reading line (word $W2)"; else say "FAIL the column came back on another word ($W0 -> $W2)"; fi
if [ -n "$H1" ] && [ -n "$H2" ] && [ "$H1" -lt $((H2 / 2)) ]; then say "PASS the ticker is one line ($H1 px against the column's $H2)"; else say "FAIL the ticker is not one line high ($H1 / $H2)"; fi
[ "${W0:-0}" -gt 0 ] || say "LOOK the words were at the top when the shape changed (word ${W0:-?})"

# 7d. DOC-1g: Rehearse rolls the words after the 3-2-1, and nothing records.
adb shell touch /sdcard/Download/prompter_rehearse; sleep 1
adb logcat -c
tap $REH; settle 2
shot pr_rehearse_count
settle 5
plog | grep -E "rehearse|countdown|take began|scroll=" | head -20 | tee -a "$OUT/rehearse.txt"
RS=$(plog | grep -o 'scroll=[0-9]*' | sed 's/scroll=//'); RF=$(echo "$RS" | head -1); RL=$(echo "$RS" | tail -1)
if plog | grep -q "rehearse on" && plog | grep -q "countdown 3" && plog | grep -q "countdown 1" && plog | grep -q "countdown done, rolling"; then
    say "PASS Rehearse counts 3-2-1 then rolls"; else say "FAIL Rehearse did not count down and roll (rehearse.txt)"; fi
if [ -n "$RL" ] && [ "${RL:-0}" -gt "${RF:-0}" ]; then say "PASS rehearsing scrolls the words ($RF -> $RL px)"; else say "FAIL rehearsing did not scroll ($RF -> $RL)"; fi
RT=$(adb shell "find /sdcard/ -name '*.mp4' -newer /sdcard/Download/prompter_rehearse 2>/dev/null" | tr -d '\r' | grep -v '/\.' | tail -1)
if ! plog | grep -q "take began" && [ -z "$RT" ]; then say "PASS rehearsing does not start the recorder"; else say "FAIL a take started while rehearsing ($RT)"; fi
tap $REH; settle 2
plog | grep -q "rehearse off, back to" && say "PASS Rehearse off goes back to where it began ($(plog | grep -o 'rehearse off, back to [0-9.E-]*' | tail -1))" || say "FAIL Rehearse did not stop"

# 8. A take with the prompter open (picture on): the words are not in the file.
adb shell touch /sdcard/Download/prompter_marker; sleep 1
adb logcat -c
tap $REC; settle 2
shot pr_take_count
settle 3
adb shell screencap -p /sdcard/Download/prompter_screen.png
shot pr_recording
settle 4
# DOC-1g: the take began, the 3-2-1 showed, and only then the words rolled
plog | grep -E "take began|countdown|rolling|running=true" | head -12 | tee -a "$OUT/countdown.txt"
TB=$(plog | grep -n -m1 "take began" | cut -d: -f1); C3=$(plog | grep -n -m1 "countdown 3" | cut -d: -f1)
C1=$(plog | grep -n -m1 "countdown 1" | cut -d: -f1); GO=$(plog | grep -n -m1 "countdown done, rolling" | cut -d: -f1)
RUN=$(plog | grep -n "speed lps=.* running=true" | tail -1 | cut -d: -f1)
if [ -n "$TB" ] && [ -n "$C3" ] && [ -n "$C1" ] && [ -n "$GO" ] && [ "$TB" -lt "$C3" ] && [ "$C3" -lt "$C1" ] && [ "$C1" -lt "$GO" ]; then
    say "PASS a take with the prompter open counts 3-2-1 before the words roll"
else say "FAIL no 3-2-1 before the take's words rolled (countdown.txt; began $TB, 3 at $C3, 1 at $C1, roll $GO)"; fi
if [ -n "$RUN" ] && [ -n "$GO" ] && [ "$RUN" -gt "$C1" ]; then say "PASS the words start scrolling after the count"; else say "FAIL the words did not start after the count ($RUN)"; fi
tap $REC; settle 8
shot pr_after_take
TAKE=$(adb shell "find /sdcard/ -name '*.mp4' -newer /sdcard/Download/prompter_marker 2>/dev/null" | tr -d '\r' | grep -v '/\.' | tail -1)
echo "take: $TAKE"
if [ -z "$TAKE" ]; then say "FAIL no take was recorded with the prompter open (pr_recording.png)"
else
    say "PASS a take was recorded with the prompter open ($(basename "$TAKE"))"
    SCREEN=$(probe /sdcard/Download/prompter_screen.png)
    VIDEO=$(probe "$TAKE")
    echo "Paper colour, busiest tile: screenshot=$SCREEN take=$VIDEO"
    if [ -n "$SCREEN" ] && python3 -c "import sys; sys.exit(0 if float('$SCREEN') > 0.3 else 1)"; then
        say "PASS control: the screenshot during the take holds the prompter's Paper colour (busiest tile $SCREEN)"
    else say "FAIL control: the probe did not find the prompter on the screen ($SCREEN): the test cannot see it"; fi
    if [ -n "$VIDEO" ] && python3 -c "import sys; sys.exit(0 if float('$VIDEO') < 0.02 else 1)"; then
        say "PASS the take's frames hold no prompter pixels (busiest tile $VIDEO)"
    else say "FAIL the take's frames look like they hold the prompter ($VIDEO)"; fi
fi

# 9. H2: Screen mode shows it and the record press asks first; Audio hides it; Camera shows it again; remembered place.
tap $EYE; settle 3                                     # the picture hidden again, so the screen can be read
tap $SCR; settle 4
if ! has_soon pr_screen "Records everything on your screen"; then say "FAIL Screen mode did not open (pr_screen.png)"
elif has pr_screen "Teleprompter: # Prompter test" && has pr_screen "Speed: drag left or right"; then say "PASS Screen mode shows the prompter (H2: words and strip)"
else say "FAIL the prompter is not shown in Screen mode (pr_screen.png)"; fi
shot pr_screen
adb logcat -c
tap $REC; settle 3
shot pr_screen_card
if has_soon pr_screen_card "The teleprompter would be recorded" && has pr_screen_card "Hide the words" && has pr_screen_card "Record them"; then
    say "PASS record in Screen mode with the prompter on shows the warning card (Hide the words / Record them)"
else say "FAIL no warning card before a screen take (pr_screen_card.png)"; fi
tap_text "Hide the words" >/dev/null; settle 3
shot pr_screen_hidden
if plog | grep -q "screen card: hide the words" && ! has pr_screen_hidden "The teleprompter would be recorded"; then
    say "PASS Hide the words closes the card"
else say "FAIL Hide the words did not close the card (pr_screen_hidden.png)"; fi
# Android's own consent screen follows; it is never tapped: Back declines it, and the words come back
if has pr_screen_hidden "Start now"; then key 4; settle 3; else echo "no consent screen in front ($(adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"))"; fi
if has_soon pr_screen_after "Teleprompter: # Prompter test"; then say "PASS with no take the words come back (Hide lasts one take)"
else say "FAIL the words stayed hidden after the take was declined (pr_screen_after.png)"; fi
plog | grep -q "take began" && say "FAIL a screen take started (the consent was not meant to be given)" || say "PASS no screen take started"
shot pr_screen_after
tap $AUD; settle 4
if ! has_soon pr_audio "Tape reels"; then say "FAIL Audio mode did not open (pr_audio.png)"
elif has pr_audio "Speed: drag up or down" || has pr_audio "teleprompter"; then say "FAIL the prompter shows in Audio mode"
else say "PASS Audio mode hides the prompter"; fi
tap $CAM; settle 4
if has_soon pr_back "Teleprompter: # Prompter test"; then say "PASS back in Camera the prompter shows again"; else say "FAIL the prompter did not come back in Camera (pr_back.png)"; fi
shot pr_back
P=$(adb shell "run-as $PKG cat shared_prefs/capture_prompter.xml" 2>/dev/null | tr -d '\r' | grep -o 'place:zzPROMPTER.md" value="[0-9.E-]*"')
echo "remembered: $P"
[ -n "$P" ] && say "PASS the place in the script is remembered ($P)" || say "FAIL no remembered place for the script"

if adb shell dumpsys dropbox --print data_app_crash 2>/dev/null | grep -q "$PKG"; then say "FAIL a crash (crashes.txt)"; else say "PASS no crash"; fi
tap_text "Hide the teleprompter" >/dev/null 2>&1
adb shell rm -f /sdcard/Download/prompter_marker /sdcard/Download/prompter_screen.png
