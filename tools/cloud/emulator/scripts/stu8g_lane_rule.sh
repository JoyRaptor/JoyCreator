# STU-8g (12-22): two objects never share a moment on one lane. Three titles run the whole film, one lane each.
#   The Move tab's Up (owner's 12-18 design) HOPS over the lanes in the way (or makes a new lane), so no lane ends up with two.
#   The tool bar's Move > layer up arrow goes one lane at a time and must REFUSE an occupied one: nothing saved changes, and a
#   toast says so.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_gB 20 440 || { say "FAIL no test film"; finish; }
make_project rows_lanes "$MEDIA/TEST_gB.mp4,$MEDIA/TEST_gB.mp4" "" || { say "FAIL the door made no project"; finish; }
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
tl["textOverlays"] = [dict(id="TESTt%d" % i, text="TEST " + n, colorInt=-1, centerX=0.5, centerY=y, sizeFraction=0.14,
                           rotationDeg=0.0, startMs=0, endMs=20000) for i, (n, y) in enumerate((("AAA", 0.2), ("BBB", 0.5), ("CCC", 0.8)))]
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
lanes() { field "' '.join('%s=%s' % (o['text'][5:8], o.get('layerId')) for o in tl['textOverlays'])"; }
clash() { field "len(tl['textOverlays']) - len({o.get('layerId') for o in tl['textOverlays']})"; }
picture_box
seek 30
choose() { tap $PX $(( PY0 + (PY1 - PY0) * $1 / 100 )); settle 2; for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done; }

# the tool bar's arrows first (no drawer open): title AAA, BBB, CCC each pressed up; at least one has an occupied lane above it
close_drawer() { drawer_up || return 0; tap_text "=Close" >/dev/null 2>&1; settle 3; drawer_up && say "INFO the drawer stayed open"; }
choose 20; open_drawer $PX $(( PY0 + (PY1 - PY0) * 20 / 100 )); wake_picture
tool_tap tool_move || say "FAIL no Move tool in the tool bar"
settle 3
shot tool_move; dump tool_move
# the Move tool pressed with the title's drawer open: its panel replaces the drawer (it lay over it, run 51079765617)
check "the Move tool's panel does not lie over the open drawer" "$(grep -q move_layer_up /tmp/ui.xml && ! drawer_up && echo 1)"
picture_box
MOVED=0; FILM0=$(field "len(tl['clips'])")
for at in 20 50 80; do
    choose $at; close_drawer
    L0=$(lanes); dump
    grep -q move_layer_up /tmp/ui.xml || { tool_tap tool_move; settle 3; }
    if tap_seen "move_layer_up" >/dev/null; then
        sleep 0.3; shot "nudge_up_$at"; settle 4
        L1=$(lanes)
        say "INFO title at $at%: lanes '$L0' -> '$L1'"
        [ "$L0" != "$L1" ] && [ -n "$L1" ] && MOVED=$((MOVED + 1))
        check "STU-8g after the arrow no lane holds two titles ($(clash) shared)" "$([ "$(clash)" = 0 ] && echo 1)"
    else say "FAIL no layer up arrow with the title at $at% chosen"; fi
done
# the top title has nowhere to go; the two under it are both under a taken lane and hop over it
check "STU-8g the arrow hopped the two titles that had one above them ($MOVED of 3 moved; look at the toasts)" "$([ $MOVED = 2 ] && echo 1)"
check "STU-8g the arrows never touched the film ($FILM0 clips, now $(field "len(tl['clips'])"))" "$([ "$FILM0" = 2 ] && [ "$(field "len(tl['clips'])")" = 2 ] && echo 1)"

# the Move tab's Up: hops, never shares
key KEYCODE_BACK; settle 2
open_project >/dev/null; picture_box; seek 30
choose 80
Y=$(( PY0 + (PY1 - PY0) * 80 / 100 ))
open_drawer $PX $Y || { say "FAIL the title's drawer did not open"; shot no_drawer; finish; }
move_tab || { say "FAIL no Move tab"; finish; }
for b in Down Up; do     # (the arrows left CCC on top) n=$b; case $b in Up) B="Up, in front";; *) B="Down, behind";; esac
    L0=$(lanes)
    settle 3; dump "before_hop_$n"
    press "$B" "hop_$n"
    L1=$(lanes)
    say "INFO Move tab $n: '$L0' -> '$L1'"
    check "STU-8g Move tab $n moved it ($([ "$L0" != "$L1" ] && echo changed || echo same)) and no lane holds two ($(clash) shared)" "$([ "$L0" != "$L1" ] && [ "$(clash)" = 0 ] && echo 1)"
done
pj > "$OUT/9_end.json"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_lanes'" >/dev/null; settle 3
finish
