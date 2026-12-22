# W1-P011 device pass (12-22): the Move-in-time scrubber on an object sheet. A visualiser is added to a 20 s film by its
# tool, its sheet opened by a double-tap on its timeline row; the sheet's "Move to" scrubber is dragged; judged from the
# saved project (the visualiser's start and end both move, its length kept), then one Undo puts it back.
# (Sound and picture-in-picture moved to the Move tab's TIME buttons with STU-8v: stu8v_time_lineup.sh.)
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_vB 20 440 || { say "FAIL no test film"; finish; }
make_project p011_viz "$MEDIA/TEST_vB.mp4" "" || { say "FAIL the door made no project"; finish; }
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
viz() { field "(tl.get('waveformOverlays') or [{}])[0].get('$1', $2)"; }

# the film chosen under the playhead at ~2 s, then its Visualizer tool (the toolbar is swiped until the tool is on screen)
seek 10
tap $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * 40 / 100 )); settle 2
shot film_chosen
added=0
for k in 0 1 2 3 4; do
    if tap_seen "=Visualizer" >/dev/null; then added=1; break; fi
    swipe 900 2150 200 2150 400; settle 1
done
[ $added = 1 ] || { say "FAIL no Visualizer tool on screen"; dump no_viz_tool; finish; }
settle 5
shot viz_added
N=$(field "len(tl.get('waveformOverlays') or [])")
check "W1-P011 setup: the Visualizer tool added one visualiser ($N)" "$([ "$N" = 1 ] && echo 1)"
[ "$N" = 1 ] || finish
S0=$(viz startMs -1); E0=$(viz endMs -1)
say "INFO the visualiser runs $S0-$E0 ms"

# its sheet: a double-tap on its row under the playhead (rows above the film); the sheet shows "Move to"
seek 30
got=""
for f in 30 22 38 14 46; do
    y=$(( TY0 + (TY1 - TY0) * f / 100 ))
    dtap $(( (TX0 + TX1) / 2 )) "$y"; settle 3
    dump "sheet_try_$f"
    if python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "=Move to" >/dev/null 2>&1; then got=$y; break; fi
    key KEYCODE_BACK; settle 2
done
shot viz_sheet
[ -n "$got" ] || { say "FAIL the visualiser's sheet with its Move to scrubber did not open from its row"; finish; }
say "INFO the sheet came from a double-tap at row y $got"
read -r MX0 MY0 MX1 MY1 <<<"$(python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.match(uia.nodes(sys.argv[1]), "=Move to"):
    print(*n["b"]); break
PY
)"
R0=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -oE "^[0-9]+:[0-9]{2}[.:][0-9]+" | head -1)
# the scrubber lies under the "Move to" row: dragged right from the middle
SY=$(( MY1 + 70 ))
swipe 540 "$SY" 840 "$SY" 900; settle 4
shot viz_scrubbed
dump viz_scrubbed
S1=$(viz startMs -1); E1=$(viz endMs -1)
check "W1-P011 the Move to scrubber moved the visualiser later ($S0 -> $S1)" "$([ "$S1" -gt "$S0" ] && echo 1)"
check "W1-P011 it kept its length ($(( E0 - S0 )) -> $(( E1 - S1 )) ms)" "$([ $(( E1 - S1 )) = $(( E0 - S0 )) ] && echo 1)"
tap_seen "btn_undo" >/dev/null || tap_seen "Undo" >/dev/null || say "FAIL no Undo button"
settle 5
S2=$(viz startMs -1); N2=$(field "len(tl.get('waveformOverlays') or [])")
check "W1-P011 one Undo puts it back at $S0 (now $S2, visualisers $N2)" "$([ "$S2" = "$S0" ] && [ "$N2" = 1 ] && echo 1)"
shot undone
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST p011_viz'" >/dev/null; settle 3
finish
