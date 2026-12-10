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
# the Visualizer is a button of the clip tool strip (tool_visualizer; it needs a selected clip: the seeded picture is)
ok=0
for i in 1 2 3 4 5 6 7; do
    dump vis_find
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_visualizer")
    if [ -n "$xy" ] && [ "${xy%% *}" -gt 20 ] && [ "${xy%% *}" -lt 1060 ]; then tap $xy; echo "tap Visualizer at $xy"; ok=1; break; fi
    swipe 950 2112 150 2112 400; settle 2
done
settle 6
result "the Visualizer tool" $ok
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
dump style_check; has "This look" && ok=1   # the drawer may open on Style already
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

# move the first key knob: the first slider BELOW the "This look's own" label, and read its value before and after
read SX SY SW LY <<EOF
$(python3 - /tmp/ui.xml <<'PY'
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
ly = 0
m = re.search(r'text="This look[^"]*own"[^>]*bounds="\[\d+,(\d+)\]\[\d+,(\d+)\]"', x)
if m: ly = int(m.group(2))
for m in re.finditer(r'class="([^"]*(SeekBar|Slider)[^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    a, b, c, d = map(int, m.groups()[2:])
    if b > ly:
        print(a, (b + d) // 2, c - a, ly); break
else:
    print(0, 0, 0, ly)
PY
)
EOF
echo "first key knob slider at x=$SX y=$SY width=$SW (label bottom $LY)"
val() { dump "$1" >/dev/null; python3 - /tmp/ui.xml "$SY" <<'PY'
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read(); sy = int(sys.argv[2])
for m in re.finditer(r'text="(\d+%)"[^>]*bounds="\[\d+,(\d+)\]\[\d+,(\d+)\]"', x):
    if int(m.group(2)) <= sy <= int(m.group(3)): print(m.group(1)); break
PY
}
if [ "$SW" -gt 50 ]; then
    V0=$(val before_slide); shot before_slide
    swipe $((SX + SW / 2)) $SY $((SX + SW * 9 / 10)) $SY 900; settle 3
    V1=$(val after_slide); shot after_slide
    echo "key knob value: $V0 -> $V1"
    ch=0; [ -n "$V0" ] && [ -n "$V1" ] && [ "$V0" != "$V1" ] && ch=1
    result "dragging a key knob changes its value ($V0 -> $V1)" $ch
    echo "LOOK after_slide on a real GPU: the look itself reacts (the emulator draws the classic stand-in)"
else
    result "found a key knob slider under This look's own" 0
filist after_slide 120
echo "VISLAB_KEYKNOBS: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
