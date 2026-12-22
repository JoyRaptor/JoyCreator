# W1-P011 (12-22): a visualiser and an adjustment layer can be moved in time from their own drawer's Move tab. (Their old
# "Move to" sheet is not opened by anything any more; the Move tab the owner picked on 12-18 had no entry for these two.)
#   Each: 3-8 s in a 20 s film, chosen by its row, drawer opened, Move tab: End here stretches its end, Start here pulls its front,
#   Line up start takes it whole onto the film's start with its length kept, one Undo puts that back.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_mB 20 440 || { say "FAIL no test film"; finish; }
near() { [ $(( $1 - $2 )) -le "$3" ] && [ $(( $2 - $1 )) -le "$3" ]; }
# (the clock is read until two readings agree: once it was still the old one, run 51073287102)
here() { local a k; seek "$1"; CLOCK=$(clock_ms); for k in 1 2 3 4 5; do a=$CLOCK; settle 2; CLOCK=$(clock_ms); [ "$a" = "$CLOCK" ] && break; done; }

one() {    # one <viz|adj>
    local kind=$1 S E S1 E1 k f
    make_project "p011_$kind" "$MEDIA/TEST_mB.mp4" "" || { say "FAIL $kind: the door made no project"; return; }
    pj > "$OUT/${kind}_made.json"
    python3 - "$OUT/${kind}_made.json" "$OUT/${kind}_set.json" "$kind" <<'PY' || { say "FAIL $kind: project not as expected"; return; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
if sys.argv[3] == "viz":
    tl["waveformOverlays"] = [dict(id="TESTviz", styleId="neon_bars", name="TEST viz", startMs=3000, endMs=8000,
                                   centerX=0.5, centerY=0.5, widthFraction=0.8, heightFraction=0.4)]
else:
    tl["adjustmentLayers"] = [dict(id="TESTadj", layerId="adjustment", name="TEST adj", startMs=3000, durationMs=5000)]
json.dump(p, open(sys.argv[2], "w"))
PY
    put_project "$OUT/${kind}_set.json"
    open_project || { say "FAIL $kind: no timeline"; shot "${kind}_no_timeline"; return; }
    st() { if [ "$kind" = viz ]; then field "tl['waveformOverlays'][0].get('startMs', 0)"; else field "tl['adjustmentLayers'][0].get('startMs', 0)"; fi; }
    en() { if [ "$kind" = viz ]; then field "tl['waveformOverlays'][0].get('endMs', -1)"; else field "(lambda a: a.get('startMs', 0) + a.get('durationMs', 0))(tl['adjustmentLayers'][0])"; fi; }
    seek 25
    # its row, under the playhead: a hold there opens the drawer
    for f in 45 40 50; do     # not higher: a tap on the ruler makes a bookmark
        k=$(( TY0 + (TY1 - TY0) * f / 100 ))
        tap $(( (TX0 + TX1) / 2 )) $k; settle 2
        tap_text "=Got it" >/dev/null 2>&1; settle 1
        dtap $(( (TX0 + TX1) / 2 )) $k; settle 4
        drawer_up && break
    done
    drawer_up || { picture_box; open_drawer $PX $PY; }
    [ "$kind" = viz ] && wake_picture
    drawer_up || { say "FAIL $kind: its drawer did not open"; shot "${kind}_no_drawer"; dump "${kind}_no_drawer"; return; }
    shot "${kind}_drawer"
    move_tab || { say "FAIL $kind: no Move tab in its drawer"; dump "${kind}_no_move_tab"; return; }
    check "W1-P011 $kind: its drawer has a Move tab" 1
    shot "${kind}_move_tab"; dump "${kind}_move_tab"
    S=$(st); E=$(en); say "INFO $kind runs $S-$E ms"
    here 50; press "End here: stretch" "${kind}_end_here"
    S1=$(st); E1=$(en)
    check "W1-P011 $kind End here at $CLOCK ms: end $E -> $E1, start stayed $S1" "$([ "$E1" != "$E" ] && near "$E1" "$CLOCK" 1000 && [ "$S1" = "$S" ] && echo 1)"
    E=$E1
    here 5; press "Start here: stretch" "${kind}_start_here"
    S1=$(st); E1=$(en)
    check "W1-P011 $kind Start here at $CLOCK ms: start $S -> $S1, end stayed $E1" "$([ "$S1" != "$S" ] && near "$S1" "$CLOCK" 1000 && [ "$E1" = "$E" ] && echo 1)"
    S=$S1
    press "Line its end up" "${kind}_line_end"
    S1=$(st); E1=$(en)
    check "W1-P011 $kind Line up end with the film: $S-$E -> $S1-$E1, length kept" "$(near "$E1" 20023 60 && near $(( E1 - S1 )) $(( E - S )) 2 && echo 1)"
    tap_seen "btn_undo" >/dev/null || tap_seen "Undo" >/dev/null || say "FAIL $kind: no Undo button"
    settle 5
    check "W1-P011 $kind one Undo puts it back at $S-$E (now $(st)-$(en))" "$([ "$(st)" = "$S" ] && [ "$(en)" = "$E" ] && echo 1)"
    shot "${kind}_undone"
    pj > "$OUT/${kind}_end.json"
    adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST p011_$kind'" >/dev/null; settle 3
}
one viz
one adj
finish
