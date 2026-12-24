# STU-8v (12-22): several objects selected on the timeline line up with EACH OTHER (owner 12-18): the first stays, the rest move,
# every length kept, one Undo for all. Three titles of 1.5, 1 and 0.7 s in a 20 s film; select mode, a box drawn over their row,
# More, then "Line up starts" and, after the Undo, "Line up ends".
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_nB 20 440 || { say "FAIL no test film"; finish; }
make_project rows_many "$MEDIA/TEST_nB.mp4" "" || { say "FAIL the door made no project"; finish; }
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1]))
p["timeline"]["textOverlays"] = [
    dict(id="TESTt%d" % i, text=t, colorInt=-1, centerX=0.5, centerY=y, sizeFraction=0.1, rotationDeg=0.0, startMs=a, endMs=b)
    for i, (t, y, a, b) in enumerate([("AAA", 0.2, 2000, 3500), ("BBB", 0.5, 5000, 6000), ("CCC", 0.8, 7500, 8200)])]
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
times() { field "' '.join('%s=%d-%d' % (t['text'], t.get('startMs', 0), t.get('endMs', 0)) for t in sorted(tl['textOverlays'], key=lambda t: t['text']))"; }
seek 25
shot opened
START=$(times); say "INFO at the start: $START"
tap_seen "btn_select_mode" || { say "FAIL no select button"; dump no_select; finish; }
settle 2; shot select_mode

# the box: from the empty start of the titles' row, over all three; the row is found by trying heights until the menu comes
menu() {    # menu <line>: More, then the line
    local f y
    for f in ${ROW:-45 38 52 32}; do
        y=$(( TY0 + (TY1 - TY0) * f / 100 ))
        # (60 dp at each side scroll the timeline while a box is drawn, run 51131388805: the hold then met no title)
        swipe $(( TX0 + (TX1 - TX0) * 195 / 1000 )) $(( y - 12 )) $(( TX0 + (TX1 - TX0) * 795 / 1000 )) $(( y + 12 )) 1500; settle 2
        shot "box_$f"
        tap_seen "Fade, trim, line up" || continue                # More, the button for what is picked (a hold picks now)
        for i in 1 2 3 4 5 6 7 8; do                             # Joybot moves beside the list: read until it answers
            settle 1; adb shell rm -f /sdcard/ui.xml; dump
            grep -q "$1" /tmp/ui.xml && break
        done
        if tap_seen "=$1"; then ROW=$f; settle 4; return 0; fi
    done
    return 1
}
for w in starts ends; do
    menu "Line up $w" || { say "FAIL STU-8v $w: no menu for several selected"; dump "no_menu_$w"; vt "no_menu_$w"; finish; }
    NOW=$(times); shot "lined_up_$w"
    say "INFO $w: $NOW"
    check "STU-8v several selected line up their $w: one stays, all lengths kept" "$(python3 - "$w" "$START" "$NOW" <<'PY'
import sys
w = sys.argv[1]
q = lambda s: {a.split("=")[0]: tuple(map(int, a.split("=")[1].split("-"))) for a in s.split()}
a, b = q(sys.argv[2]), q(sys.argv[3])
k = 0 if w == "starts" else 1
ok = len(a) == 3 and a.keys() == b.keys() and a != b and len({v[k] for v in b.values()}) == 1 and any(a[n] == b[n] for n in a) \
    and all(a[n][1] - a[n][0] == b[n][1] - b[n][0] for n in a)
print(1 if ok else 0)
PY
)"
    L=$(field "len({t.get('layerId') for t in tl['textOverlays']})")
    check "STU-8v $w: the three now at the same time each have a lane ($L lanes)" "$([ "$L" = 3 ] && echo 1)"
    tap_seen "btn_undo" >/dev/null || say "FAIL no Undo button"
    settle 5; NOW=$(times)
    check "STU-8v $w: one Undo puts all back ($NOW)" "$([ "$NOW" = "$START" ] && echo 1)"
    shot "undone_$w"
done
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_many'" >/dev/null; settle 3
finish
