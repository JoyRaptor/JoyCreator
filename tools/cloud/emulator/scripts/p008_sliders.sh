# W1-P008 + STU-4b (12-22): pictures of the drawers' sliders held mid-drag, for a look: one style everywhere, with a ring left at
# the value the drag started from. A title, a visualiser, a picture-in-picture and a sound, each in its own project; every tab with
# a slider gets a picture at rest and one with the finger still down. A slow swipe holds the finger while the picture is taken.
# Judged by script only: the slider's own value changes while held, and the picture changes with it (a frozen screen says so).
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_sB 12 440 && film TEST_sP 12 550 && sound TEST_sS 10 660 || { say "FAIL no test media"; finish; }
# slider [skip]: the box of the first slider on screen after skipping some (its accessibility class is SeekBar)
slider() { python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
skip = int(sys.argv[2])
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if not n.get("class", "").endswith("SeekBar"): continue
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
    if x1 - x0 < 200 or y1 - y0 < 10 or x0 < 0 or x1 > 1080: continue
    if skip: skip -= 1; continue
    print(x0, y0, x1, y1); break
PY
}
drag_look() {   # drag_look <label>
    local s x0 y0 x1 y1 y
    dump "$1"; s=$(slider)
    [ -n "$s" ] || { say "INFO $1: no slider on this tab"; shot "${1}_no_slider"; return; }
    read -r x0 y0 x1 y1 <<<"$s"; y=$(( (y0 + y1) / 2 ))
    shot "${1}_rest"
    # from the middle to 80% over 7 s; the picture is taken with the finger still down
    adb shell input swipe $(( x0 + (x1 - x0) / 2 )) $y $(( x0 + (x1 - x0) * 80 / 100 )) $y 7000 &
    sleep 4.5; shot "${1}_held"
    wait; settle 1
    say "INFO $1: slider $s; the held picture differs from rest: $(same_as_last && echo NO || echo yes)"
}
tabs_named() { dump; python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
print("\n".join(n["desc"] for n in uia.nodes(sys.argv[1]) if n["click"] and n["desc"] and n["cy"] < 90 and n["b"][0] > 300 and n["b"][2] < 760))
PY
}
one() {   # one <kind>
    local kind=$1 t
    local vids="$MEDIA/TEST_sB.mp4" auds=""
    [ "$kind" = pip ] && vids="$MEDIA/TEST_sB.mp4,$MEDIA/TEST_sP.mp4"
    [ "$kind" = sound ] && auds="$MEDIA/TEST_sS.m4a"
    make_project "p008_$kind" "$vids" "$auds" || { say "FAIL $kind: the door made no project"; return; }
    pj > "$OUT/${kind}_made.json"
    python3 - "$OUT/${kind}_made.json" "$OUT/${kind}_set.json" "$kind" <<'PY' || { say "FAIL $kind: project not as expected"; return; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]; k = sys.argv[3]
if k == "viz":
    tl["waveformOverlays"] = [dict(id="TESTviz", styleId="neon_bars", name="TEST viz", startMs=0, endMs=12000,
                                   centerX=0.5, centerY=0.5, widthFraction=0.8, heightFraction=0.4)]
elif k == "title":
    tl["textOverlays"] = [dict(id="TESTt", text="TEST TEXT", colorInt=-1, centerX=0.5, centerY=0.5, sizeFraction=0.16, rotationDeg=0.0, startMs=0, endMs=12000,
                               fx={"cards": [{"id": "invert", "slot": 0}], "nextSlot": 1})]
elif k == "pip":
    c = tl["clips"].pop(1); c["layerId"] = "TESTpip"; c["overlayStartMs"] = 0; tl["overlayClips"] = [c]
json.dump(p, open(sys.argv[2], "w"))
PY
    put_project "$OUT/${kind}_set.json"
    open_project || { say "FAIL $kind: no timeline"; return; }
    picture_box; seek 30
    if [ "$kind" = viz ]; then     # by its row: a double-tap in the picture is the text editor's and the film's too
        t=$(( TY0 + (TY1 - TY0) * 45 / 100 ))
        tap $(( (TX0 + TX1) / 2 )) $t; settle 2; tap_text "=Got it" >/dev/null 2>&1; settle 1
        drawer_up || { dtap $(( (TX0 + TX1) / 2 )) $t; settle 4; }
    elif [ "$kind" = sound ]; then
        for t in 85 78 92 70; do
            hold $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * t / 100 )) 1100; settle 4
            drawer_up && { dump try; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qi "sound" && break; key KEYCODE_BACK; settle 2; }
        done
    elif [ "$kind" = pip ]; then
        tap $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * 45 / 100 )); settle 2
        tap_text "=Got it" >/dev/null 2>&1; settle 1
        open_drawer $(( PX0 + (PX1 - PX0) * 75 / 100 )) $(( PY0 + (PY1 - PY0) * 22 / 100 ))
    else
        tap $PX $PY; settle 2; tap_text "=Got it" >/dev/null 2>&1; settle 1
        open_drawer $PX $PY
    fi
    # (two shell taps can land too far apart here and count as single ones: again, on its row)
    [ "$kind" = viz ] || [ "$kind" = pip ] && for k in 1 2 3 4; do
        drawer_up && break
        dtap $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * 45 / 100 )); settle 4
    done
    drawer_up || { say "FAIL $kind: its drawer did not open"; shot "${kind}_no_drawer"; return; }
    for k in 1 2 3; do tap_seen "=Got it" >/dev/null; settle 1; done
    case $kind in viz|title) wake_picture;; esac
    drag_look "${kind}_first"
    tabs_named > /tmp/tabs.txt; mapfile -t NAMES < /tmp/tabs.txt
    say "INFO $kind tabs: ${NAMES[*]}"
    for t in "${NAMES[@]}"; do
        case "$t" in Move|Mute|"Start here"|"End here"|"Split at playhead") continue;; esac     # buttons, not tabs
        open_tab "$t" || continue
        drag_look "${kind}_$(echo "$t" | tr -cd 'A-Za-z')"
    done
    adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST p008_$kind'" >/dev/null; settle 3
}
for k in viz pip sound title; do one $k; done
finish
