# STU-8v device pass (12-22): the Move tab's TIME and LINE UP buttons on objects set apart in time, judged from the saved
# project; plus W1-P009 (a double-tap closes the drawer a double-tap opened) and, on the sound, what the Move tab offers
# for moving it in time (W1-P011).
#   A text 2-5 s and a 4 s sound at 12 s over a 20 s film.
#   Text (no fixed length): End here at ~6 s stretches its end; Start here at ~1 s pulls its front; the "To ..." chip
#   cycles; Line up start / end move it whole onto the chosen object's start / end; Full length fills the film; a second
#   Full length (already the whole film) is reported.
#   Sound (its length is its footage): Start here slides it, same length, to start at the playhead; End here slides it
#   to end there.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_rB 20 440 || { say "FAIL no test film"; finish; }
sound TEST_rS 4 660 || { say "FAIL no test sound"; finish; }
make_project rows_move "$MEDIA/TEST_rB.mp4" "$MEDIA/TEST_rS.m4a" || { say "FAIL the door made no project"; finish; }
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
assert len(tl["clips"]) == 1 and len(tl.get("audioClips", [])) == 1, (len(tl["clips"]), len(tl.get("audioClips", [])))
tl["audioClips"][0]["offsetMs"] = 12000
tl["textOverlays"] = [dict(id="TESTtext1", text="TEST TEXT", colorInt=-1, centerX=0.5, centerY=0.3, sizeFraction=0.12,
                           rotationDeg=0.0, startMs=2000, endMs=5000)]
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
shot opened

for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
picture_box
TXY="$PX $(( PY0 + (PY1 - PY0) * 30 / 100 ))"
say "INFO picture box $PX0 $PY0 $PX1 $PY1, text at $TXY, timeline $TX0 $TY0 $TX1 $TY1"
txt() { field "tl['textOverlays'][0].get('$1', $2)"; }

# the text: chosen at ~3.4 s by a tap on it; its drawer by a double-tap on it (W1-P009 then closes it the same way)
seek 17
tap $TXY; settle 2
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
shot text_chosen
open_drawer $TXY || { say "FAIL the text's drawer did not open"; shot no_text_drawer; finish; }
shot text_drawer
check "W1-P009: the text's drawer opened by a double-tap on the text" 1
dtap $TXY; settle 3
drawer_up && check "W1-P009: a second double-tap closed it" 0 || check "W1-P009: a second double-tap closed it" 1
shot after_second_double_tap

# at <percent>: close the drawer, move the playhead, reopen the chosen object's drawer on its Move tab; CLOCK set
at() {
    drawer_up && { key KEYCODE_BACK; settle 2; }
    seek "$1"; CLOCK=$(clock_ms)
    if [ $# -ge 3 ]; then open_drawer "$2" "$3"; elif [ -n "${2:-}" ]; then open_drawer $2; else open_drawer; fi && move_tab
}

at 30 "$TXY" || say "FAIL no Move tab on the text"
shot text_move_tab; dump text_move_tab
S0=$(txt startMs 0); press "End here: stretch" text_end_here
E1=$(txt endMs -1); S1=$(txt startMs 0)
check "STU-8v text End here at $CLOCK ms: its end went there ($E1), its start stayed ($S1)" "$([ "$E1" -gt 0 ] && [ $(( E1 - CLOCK )) -le 1000 ] && [ $(( CLOCK - E1 )) -le 1000 ] && [ "$S1" = "$S0" ] && echo 1)"

at 5 || say "FAIL no Move tab on the text (2)"
press "Start here: stretch" text_start_here
S2=$(txt startMs 0); E2=$(txt endMs -1)
check "STU-8v text Start here at $CLOCK ms: its front went there ($S2), its end stayed ($E2)" "$([ $(( S2 - CLOCK )) -le 1000 ] && [ $(( CLOCK - S2 )) -le 1000 ] && [ "$E2" = "$E1" ] && echo 1)"

# LINE UP: the chip names the nearest object; a tap goes to the next
dump chip0; C0=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "To " | head -1)
tap_text "Lining up with" >/dev/null 2>&1 || tap_text "To " >/dev/null 2>&1; settle 2
dump chip1; C1=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "To " | head -1)
say "INFO chip before: $C0 | after a tap: $C1"
check "STU-8v the line-up chip names an object and a tap moves it to the next" "$([ -n "$C0" ] && [ -n "$C1" ] && [ "$C0" != "$C1" ] && echo 1)"
case "$C1" in *rS*|*TEST_rS*|*[Ss]ound*) T0=12000; T1=16000; TN=sound;; *) T0=0; T1=20000; TN=film;; esac
LEN=$(( E2 - S2 ))
press "Line its start up" text_line_start
S3=$(txt startMs 0); E3=$(txt endMs -1)
check "STU-8v Line up start onto the $TN (at $T0): start $S3, length kept $(( E3 - S3 )) of $LEN" "$([ $(( S3 - T0 )) -le 50 ] && [ $(( T0 - S3 )) -le 50 ] && [ $(( E3 - S3 )) = "$LEN" ] && echo 1)"
press "Line its end up" text_line_end
S4=$(txt startMs 0); E4=$(txt endMs -1)
check "STU-8v Line up end onto the $TN (at $T1): end $E4, length kept $(( E4 - S4 ))" "$([ $(( E4 - T1 )) -le 50 ] && [ $(( T1 - E4 )) -le 50 ] && [ $(( E4 - S4 )) = "$LEN" ] && echo 1)"
press "Full length: grow" text_full
S5=$(txt startMs 0); E5=$(txt endMs 9223372036854775807); L5=$(txt layerId "'-'")
check "STU-8v text Full length: from the film's start ($S5) to its end ($E5)" "$([ "$S5" -le 50 ] && { [ "$E5" -ge 19900 ]; } && echo 1)"
press "Full length: grow" text_full_again
L6=$(txt layerId "'-'"); E6=$(txt endMs 9223372036854775807)
say "INFO second Full length on a text that already fills the film: lane $L5 -> $L6, end $E5 -> $E6 (see the picture's toast)"

# the sound: chosen at ~14 s by a hold on its tape, on the first row under the film that opens a sound drawer
drawer_up && { key KEYCODE_BACK; settle 2; }
seek 70
SND=""
for f in 55 62 70 78 86 94; do
    y=$(( TY0 + (TY1 - TY0) * f / 100 ))
    hold $(( (TX0 + TX1) / 2 )) "$y" 900; settle 3
    if drawer_up; then
        dump snd_try_$f
        if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qiE "TEST_rS|sound|volume|Voice"; then SND="$(( (TX0 + TX1) / 2 )) $y"; break; fi
        key KEYCODE_BACK; settle 2
    fi
    key KEYCODE_BACK >/dev/null 2>&1; settle 1
    open_project >/dev/null; seek 70
done
shot sound_drawer
if [ -z "$SND" ]; then
    say "FAIL the sound's drawer was not reached by a hold on its tape"
else
    say "INFO the sound's drawer came from a hold at $SND"
    move_tab || say "FAIL no Move tab on the sound"
    shot sound_move_tab; dump sound_move_tab
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "time|scrub|slide|here|footage" | head -12 > "$OUT/sound_move_controls.txt"
    say "INFO sound Move tab controls: $(tr '\n' ';' < "$OUT/sound_move_controls.txt" | cut -c1-400)"
    snd() { field "tl['audioClips'][0].get('$1', $2)"; }
    O0=$(snd offsetMs 0)
    at 25 $SND || say "FAIL no Move tab on the sound (2)"
    press "Start here: slide" sound_start_here
    O1=$(snd offsetMs 0)
    check "STU-8v sound Start here at $CLOCK ms slides it there ($O0 -> $O1)" "$([ $(( O1 - CLOCK )) -le 1000 ] && [ $(( CLOCK - O1 )) -le 1000 ] && echo 1)"
    at 60 $SND || say "FAIL no Move tab on the sound (3)"
    press "End here: slide" sound_end_here
    O2=$(snd offsetMs 0)
    check "STU-8v sound End here at $CLOCK ms slides its end there (start $O2, end $(( O2 + 4000 )))" "$([ $(( O2 + 4000 - CLOCK )) -le 1000 ] && [ $(( CLOCK - O2 - 4000 )) -le 1000 ] && echo 1)"
    say "INFO the sound kept its length: $(field "tl['audioClips'][0]['outPointMs'] - tl['audioClips'][0]['inPointMs']") ms"
fi
pj > "$OUT/9_end.json"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_move'" >/dev/null; settle 3
finish
