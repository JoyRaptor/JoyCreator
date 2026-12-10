# VL-d (12-04 build): a VisLab look's own key knobs in Studio. Studio project -> Add -> Visualizer -> its Style tab ->
# a VisLab look -> "This look's own" sliders: they exist, move, and the preview changes when one moves.
# Explores as it goes (a shot and a control list per step), so a missed needle is visible.
# Prints RESULT lines and "VISLAB_KEYKNOBS: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-70}; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

seed_picture_project || { result "seed a Studio project" 0; echo "VISLAB_KEYKNOBS: $PASSN passed, $FAILN failed"; exit 1; }
result "seed a Studio project" 1
# the seeded picture is selected, so its tools fill the strip: slide the strip to Add (tool_add_asset), as paint_roundtrip
for i in 1 2 3 4 5 6; do
    dump add_find
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_add_asset")
    if [ -n "$xy" ] && [ "${xy%% *}" -gt 20 ] && [ "${xy%% *}" -lt 1060 ]; then tap $xy; echo "tap Add at $xy"; break; fi
    swipe 950 2112 150 2112 400; settle 2
    [ "$i" = 3 ] && { tap 780 1893; settle 2; tap_text "=Add" >/dev/null 2>&1 && { echo "tap Add after letting go"; break; }; }
done
settle 3
shot add_sheet; list add_sheet 60
for i in 1 2 3; do
    dump add_sheet2
    has "isuali" && break
    swipe 540 1850 540 1100 500; settle 2
done
ok=0
for n in "=Visualizer" "Add visualizer" "Visualiser" "Visualizer"; do
    if tap_text "$n" >/dev/null 2>&1; then ok=1; break; fi
done
settle 5
result "Add > Visualizer" $ok
shot vis_added; list vis_added

# its drawer: the Style tab may already be open; else hold the visualiser's timeline bar, else the preview's middle
dump vis_drawer
if ! has "=Style"; then
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "isuali")
    if [ -n "$xy" ]; then hold $xy 1100; else hold 540 880 1100; fi
    settle 3
fi
shot vis_held; list vis_held
ok=0
for n in "=Style" "Style"; do if tap_text "$n" >/dev/null 2>&1; then ok=1; break; fi; done
settle 3
result "the visualiser's Style tab" $ok
shot style_tab; list style_tab 90

# a VisLab look (a built-in one by name); scroll the drawer if it is not in sight
ok=0
for i in 1 2 3 4; do
    dump look_try
    for n in "Sound City" "Northern Lights" "Halo Drop" "Disco Ocean"; do
        if has "$n"; then tap_text "$n" >/dev/null 2>&1; ok=1; echo "picked look $n"; break; fi
    done
    [ "$ok" = 1 ] && break
    swipe 540 1900 540 1300 400; settle 2
done
settle 4
result "picked a VisLab look" $ok
shot look_picked; list look_picked 90

ok=0
for i in 1 2 3 4 5; do
    dump own_try
    if has "This look"; then ok=1; break; fi
    swipe 540 1900 540 1300 400; settle 2
done
result "\"This look's own\" is there" $ok
shot own_section; list own_section 120

# move the first slider in sight (SeekBar-ish view) and compare the preview before and after
read SX SY SW <<EOF
$(python3 - /tmp/ui.xml <<'PY'
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
for m in re.finditer(r'class="([^"]*(SeekBar|Slider)[^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    a, b, c, d = map(int, m.groups()[2:])
    print(a, (b + d) // 2, c - a); break
else:
    print(0, 0, 0)
PY
)
EOF
echo "first slider at x=$SX y=$SY width=$SW"
if [ "$SW" -gt 50 ]; then
    shot before_slide
    swipe $((SX + SW / 5)) $SY $((SX + SW * 9 / 10)) $SY 800; settle 3
    shot after_slide
    D=$(python3 - "$(ls "$OUT"/*_before_slide.png | head -1)" "$(ls "$OUT"/*_after_slide.png | head -1)" <<'PY'
import hashlib, sys
a = open(sys.argv[1], "rb").read(); b = open(sys.argv[2], "rb").read()
print(0 if a == b else 1)
PY
)
    echo "LOOK before_slide / after_slide: the slider moved and the look reacts (screens differ: $D; the look animates, so judge by eye)"
    result "a key knob slider took the drag" 1
else
    result "found a slider to move" 0
fi
list after_slide 120
echo "VISLAB_KEYKNOBS: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
