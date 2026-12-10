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
#   - Screen and Audio modes hide it; back in Camera it shows again; no crash.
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
ok=1; for d in "Start scrolling" "=Faster" "=Slower" "Back to the top" "Look, size and mirror" "Hide the teleprompter" "Choose the script"; do
    has pr_open "$d" || { ok=0; echo "missing: $d"; }; done
[ $ok = 1 ] && say "PASS the controls are there (start, faster, slower, top, look, hide, script)" || say "FAIL a control is missing (pr_open.png)"
if has pr_open "Speed: drag up or down"; then say "PASS the speed strip is there"; else say "FAIL no speed strip (pr_open.png)"; fi
tap_text "Look, size and mirror" >/dev/null; settle 3
shot pr_tune
ok=1; for d in "=Clean dark" "=Paper" "=Big prompter" "=Obsidian-like" "=Typewriter" "Bigger words" "Narrower column" "Mirror the words"; do
    has pr_tune "$d" || { ok=0; echo "missing tune part: $d"; }; done
[ $ok = 1 ] && say "PASS the look sheet: five looks, size, width, mirror" || say "FAIL the look sheet is missing a part (pr_tune.png)"
tap_text "=Paper" >/dev/null; settle 2
key 4; settle 2
plog | grep -q "tuned look=paper" && say "PASS the Paper look applies" || say "FAIL the Paper look did not apply"
shot pr_paper
dump pr_paper


# Every place is read now, from this still screen (the picture hidden, the words paused): with the live picture on, the
# screen reader cannot read the screen, so later taps go by these places.
mid() { set -- $1; [ $# = 4 ] && echo "$((($1 + $3) / 2)) $((($2 + $4) / 2))"; }
WB=$(box pr_paper "Teleprompter: # Prompter test"); SB=$(box pr_paper "Speed: drag up or down")
PB=$(python3 "$HERE_LIB/uia.py" find "$OUT/ui_pr_paper.xml" capture_picture | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | head -1 | tr -d '(),')
EYE=$(mid "$(box pr_paper "Show the picture")"); REC=$(mid "$(box pr_paper "Start recording")")
SCR=$(mid "$(box pr_paper "Record the screen")"); AUD=$(mid "$(box pr_paper "Record sound only")")
CAM=$(mid "$(box pr_paper "Record with the camera")")
echo "words [$WB] strip [$SB] picture [$PB] eye [$EYE] record [$REC] modes [$CAM] [$SCR] [$AUD]"
if [ -z "$WB" ] || [ -z "$SB" ] || [ -z "$PB" ] || [ -z "$EYE" ] || [ -z "$REC" ] || [ -z "$SCR" ]; then
    say "FAIL could not read the screen's places (ui_pr_paper.xml); the rest cannot run"; exit 0
fi
set -- $WB; WX=$((($1 + $3) / 2)); WY=$((($2 + $4) / 2)); WBOT=$4
set -- $SB; SX=$((($1 + $3) / 2)); SY=$((($2 + $4) / 2)); SBOT=$4
set -- $PB; PX=$(( $1 + ($3 - $1) / 3 )); PY=$(( (WBOT + $4) / 2 ))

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
tap $SX $((SBOT - 8)); settle 2
L=$(plog | grep -o 'speed lps=[-0-9.]*' | tail -1 | sed 's/speed lps=//')
echo "strip tap near the bottom: lps=$L"
if [ -n "$L" ] && python3 -c "import sys; sys.exit(0 if float('$L') > 4 else 1)"; then say "PASS a tap near the strip's bottom sets a fast forward speed ($L)"; else say "FAIL the strip's knob did not set the speed ($L)"; fi
tap $SX $SY; settle 2
L=$(plog | grep -o 'speed lps=[-0-9.]*' | tail -1 | sed 's/speed lps=//')
[ "$L" = "0.0" ] && say "PASS the strip's middle stops" || say "FAIL the middle did not stop ($L)"
# a press that stays inside the touch slop past the long-press time, then drifts: the strip itself moves
adb logcat -c
swipe $SX $SY $((SX - 14)) $SY 1800; settle 2
plog | grep -q "strip moved to" && say "PASS long-press then drag moves the strip ($(plog | grep -o 'strip moved to [0-9.,]*' | tail -1))" || say "FAIL the strip did not move on long-press and drag"
P2=$(adb shell "run-as $PKG cat shared_prefs/capture_prompter.xml" 2>/dev/null | tr -d '\r' | grep -o 'strip_x" value="[0-9.]*"')
[ -n "$P2" ] && say "PASS the strip's place is remembered ($P2)" || say "FAIL the strip's place is not saved"
shot pr_strip_moved

# 8. A take with the prompter open (picture on): the words are not in the file.
adb shell touch /sdcard/Download/prompter_marker; sleep 1
tap $REC; settle 5
adb shell screencap -p /sdcard/Download/prompter_screen.png
shot pr_recording
settle 4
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

# 9. Screen and Audio hide it; Camera shows it again; remembered place.
tap $EYE; settle 3                                     # the picture hidden again, so the screen can be read
tap $SCR; settle 4
if ! has_soon pr_screen "Records everything on your screen"; then say "FAIL Screen mode did not open (pr_screen.png)"
elif has pr_screen "Speed: drag up or down" || has pr_screen "teleprompter"; then say "FAIL the prompter shows in Screen mode"
else say "PASS Screen mode hides the prompter (words, strip, button)"; fi
shot pr_screen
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
