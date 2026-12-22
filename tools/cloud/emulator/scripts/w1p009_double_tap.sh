# W1-P009 (12-22): a double-tap on an object in the picture opens its drawer, a second one closes it. No hold is ever used
# (a hold opens the drawer too, but by design a double-tap closes only a drawer a double-tap opened). Two shell taps can land
# too far apart on a slow emulator and then count as two single taps, which change nothing: each double-tap is tried up to 4 times.
# Also asks whether the app really stops drawing once the drawer is open (earlier runs gave identical screenshots from there on):
# frames drawn by the app (gfxinfo) are counted across a change, beside the screenshots.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_dB 20 440 || { say "FAIL no test film"; finish; }
make_project rows_dtap "$MEDIA/TEST_dB.mp4" "" || { say "FAIL the door made no project"; finish; }
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
tl["textOverlays"] = [dict(id="TESTtext1", text="TEST TEXT", colorInt=-1, centerX=0.5, centerY=0.5, sizeFraction=0.16,
                           rotationDeg=0.0, startMs=0, endMs=20000)]
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
picture_box
seek 30
tap $PX $PY; settle 2
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
shot chosen
frames() { adb shell dumpsys gfxinfo "$PKG" | grep -m1 "Total frames rendered" | grep -oE "[0-9]+"; }

# until_drawer <up|down> <x> <y>: double-taps until the drawer is so; prints how many it took (0 = never)
until_drawer() {
    local k
    for k in 1 2 3 4; do
        dtap "$2" "$3"; settle 4
        if drawer_up; then [ "$1" = up ] && { echo $k; return; }; else [ "$1" = down ] && { echo $k; return; }; fi
    done
    echo 0
}
for round in 1 2; do
    picture_box
    N=$(until_drawer up $PX $PY)
    check "W1-P009 round $round: a double-tap on the text opened its drawer (try $N)" "$([ "$N" != 0 ] && echo 1)"
    [ "$N" = 0 ] && break
    [ $round = 1 ] && { wake_picture; picture_box; }
    F0=$(frames)
    shot "open_$round"
    picture_seen "$(ls "$OUT"/*open_$round.png | tail -1)" || say "INFO the film was not found in the picture"
    say "INFO round $round: the text is now at $PX $PY"
    N=$(until_drawer down $PX $PY)
    F1=$(frames)
    shot "closed_$round"
    check "W1-P009 round $round: a second double-tap on the text closed it (try $N)" "$([ "$N" != 0 ] && echo 1)"
    check "W1-P009 round $round: the picture shows it closed too" "$(same_as_last || echo 1)"
    say "INFO frames drawn by the app across the close: $F0 -> $F1; screenshot the same as before: $(same_as_last && echo yes || echo no)"
    [ "$N" = 0 ] && { vt stuck; dump stuck; break; }
done
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_dtap'" >/dev/null; settle 3
finish
