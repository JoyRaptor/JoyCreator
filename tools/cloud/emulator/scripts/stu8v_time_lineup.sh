# STU-8v device pass (12-22): the Move tab's TIME and LINE UP buttons on objects set apart in time, judged from the saved
# project; plus W1-P009 (a double-tap closes the drawer a double-tap opened).
#   A text 2-5 s and a 4 s sound at 12 s over a 20 s film. The drawer opens at the top and leaves the timeline usable, so it
#   stays open and the playhead is moved on the overview strip under it.
#   Text (no fixed length): End here at ~6 s stretches its end; Start here at ~1 s pulls its front; the "To ..." chip
#   cycles; Line up start / end / centre move it whole onto the chosen object; Full length fills the film; a second Full
#   length (already the whole film) is reported.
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
near() { [ $(( $1 - $2 )) -le "$3" ] && [ $(( $2 - $1 )) -le "$3" ]; }   # near a b tolerance

# ── the text: chosen at ~3.4 s by a tap on it; its drawer by a double-tap on it; W1-P009: a second double-tap closes it ──
seek 17
tap $TXY; settle 2
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
shot text_chosen
open_drawer $TXY || { say "FAIL the text's drawer did not open"; shot no_text_drawer; finish; }
shot text_drawer
check "W1-P009: the text's drawer opened by a double-tap on the text" 1
picture_box; picture_seen "$(ls "$OUT"/*text_drawer.png | tail -1)" || say "INFO the film was not found in the drawer picture"
TXY2="$PX $(( PY0 + (PY1 - PY0) * 30 / 100 ))"     # the drawer draws the picture lower than its layout box
dtap $TXY2; settle 3
shot after_second_double_tap
if drawer_up; then
    check "W1-P009: a second double-tap on the text (at $TXY2) closed it" 0
    dtap $PX $PY; settle 3
    drawer_up && say "INFO a double-tap on the picture's middle did not close it either" || say "INFO a double-tap on the picture's middle closed it"
else
    check "W1-P009: a second double-tap on the text (at $TXY2) closed it" 1
fi
drawer_up || open_drawer $TXY || { say "FAIL the text's drawer did not open again"; finish; }
move_tab || { say "FAIL no Move tab on the text"; dump no_text_move_tab; }
shot text_move_tab

here() { seek "$1"; CLOCK=$(clock_ms); }
E0=$(txt endMs -1); S0=$(txt startMs 0)
here 30; press "End here: stretch" text_end_here
E1=$(txt endMs -1); S1=$(txt startMs 0)
check "STU-8v text End here at $CLOCK ms: its end moved there ($E0 -> $E1), its start stayed ($S1)" "$([ "$E1" != "$E0" ] && near "$E1" "$CLOCK" 1000 && [ "$S1" = "$S0" ] && echo 1)"
here 5; press "Start here: stretch" text_start_here
S2=$(txt startMs 0); E2=$(txt endMs -1)
check "STU-8v text Start here at $CLOCK ms: its front moved there ($S1 -> $S2), its end stayed ($E2)" "$([ "$S2" != "$S1" ] && near "$S2" "$CLOCK" 1000 && [ "$E2" = "$E1" ] && echo 1)"

chip() { dump "$1"; python3 "$HERE_LIB/scripts/chip_text.py" /tmp/ui.xml "$HERE_LIB"; }
C0=$(chip chip0)
tap_seen "Lining up with" >/dev/null || tap_seen "To " >/dev/null; settle 2
C1=$(chip chip1)
say "INFO line-up chip: '$C0', after a tap '$C1'"
check "STU-8v the line-up chip names an object and a tap moves it to the next" "$([ -n "$C0" ] && [ -n "$C1" ] && [ "$C0" != "$C1" ] && echo 1)"
SL=$(field "tl['audioClips'][0]['outPointMs'] - tl['audioClips'][0]['inPointMs']")
FILM=$(field "tl['clips'][0]['outPointMs'] - tl['clips'][0]['inPointMs']")
case "$C1" in *rS*|*[Ss]ound*|*m4a*) T0=12000; T1=$(( 12000 + SL ));; *) T0=0; T1=$FILM;; esac
LEN=$(( E2 - S2 ))
press "Line its start up" text_line_start
S3=$(txt startMs 0); E3=$(txt endMs -1)
check "STU-8v Line up start onto '$C1' (at $T0): start $S3, length kept $(( E3 - S3 )) of $LEN" "$(near "$S3" "$T0" 50 && [ $(( E3 - S3 )) = "$LEN" ] && echo 1)"
press "Line its end up" text_line_end
S4=$(txt startMs 0); E4=$(txt endMs -1)
check "STU-8v Line up end onto '$C1' (at $T1): end $E4, length kept $(( E4 - S4 ))" "$(near "$E4" "$T1" 50 && [ $(( E4 - S4 )) = "$LEN" ] && echo 1)"
press "Centre it on" text_line_centre
S7=$(txt startMs 0); E7=$(txt endMs -1)
check "STU-8v Line up centre onto '$C1': centre $(( (S7 + E7) / 2 )) vs $(( (T0 + T1) / 2 ))" "$(near $(( (S7 + E7) / 2 )) $(( (T0 + T1) / 2 )) 50 && echo 1)"
press "Full length: grow" text_full
S5=$(txt startMs 0); E5=$(txt endMs 9223372036854775807); L5=$(txt layerId "'-'")
check "STU-8v text Full length: from the film's start ($S5) to its end ($E5 of $FILM)" "$([ "$S5" -le 50 ] && [ "$E5" -ge $(( FILM - 50 )) ] && echo 1)"
press "Full length: grow" text_full_again
L6=$(txt layerId "'-'"); E6=$(txt endMs 9223372036854775807)
say "INFO second Full length on a text that already fills the film: lane $L5 -> $L6, end $E5 -> $E6 (see the picture's toast)"
drawer_up && { key KEYCODE_BACK; settle 2; }
drawer_up && say "INFO the text drawer is still open after Back"

# ── the sound: chosen at ~14 s by a hold on its tape (the row under the film) ──
seek 70
SND=""
for f in 85 78 92 70; do
    y=$(( TY0 + (TY1 - TY0) * f / 100 ))
    hold $(( (TX0 + TX1) / 2 )) "$y" 900; settle 3
    for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; done
    if drawer_up; then
        dump snd_try_$f
        if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qE "TEST_rS[.]m4a · Sound"; then SND="$(( (TX0 + TX1) / 2 )) $y"; break; fi
        key KEYCODE_BACK; settle 2
    fi
done
shot sound_drawer
if [ -z "$SND" ]; then
    say "FAIL the sound's drawer was not reached by a hold on its tape"
else
    say "INFO the sound's drawer came from a hold at $SND"
    move_tab || say "FAIL no Move tab on the sound"
    shot sound_move_tab
    snd() { field "tl['audioClips'][0].get('$1', $2)"; }
    O0=$(snd offsetMs 0)
    here 25; press "Start here: slide" sound_start_here
    O1=$(snd offsetMs 0)
    check "STU-8v sound Start here at $CLOCK ms slides it there ($O0 -> $O1)" "$([ "$O1" != "$O0" ] && near "$O1" "$CLOCK" 1000 && echo 1)"
    here 60; press "End here: slide" sound_end_here
    O2=$(snd offsetMs 0); L2=$(field "tl['audioClips'][0]['outPointMs'] - tl['audioClips'][0]['inPointMs']")
    check "STU-8v sound End here at $CLOCK ms slides its end there (start $O1 -> $O2, end $(( O2 + L2 )))" "$([ "$O2" != "$O1" ] && near $(( O2 + L2 )) "$CLOCK" 1000 && echo 1)"
    check "STU-8v the sound kept its length through both slides ($SL -> $L2 ms)" "$([ "$SL" = "$L2" ] && echo 1)"
fi
n=$(md5sum "$OUT"/*.png | awk '{print $1}' | sort | uniq -c | sort -rn | head -1 | awk '{print $1}')
say "INFO screenshots: the most repeated picture appears $n times (more than 2 = the screen stopped redrawing)"
pj > "$OUT/9_end.json"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_move'" >/dev/null; settle 3
finish
