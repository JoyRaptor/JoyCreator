# W1-P007 in the visualizer drawer (12-11): "A knob follows" on the Style tab. Studio project with a picture layer ->
# Add -> Visualizer -> Style tab -> a VisLab look -> the "A knob follows" row -> its pill lists the look's knobs, each
# with the project's objects and what of them to follow -> Size -> "Image: Across".
# The seeded picture does not move, so the pick must end in the "nothing to follow" message: that proves the row, the
# menu and the pick reach the bake (VisKnobFollow); the baking itself is host-tested (run-visknobfollow.sh).
# Prints RESULT lines and "VISLAB_KNOBFOLLOW: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-70}; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

# the debug probe tracks the front activity only from its first broadcast on, so wake it before Studio opens
PF="com.fadcam.beta/com.fadcam.ui.faditor.puppet.PuppetFingerProbe"
adb shell am broadcast -n "$PF" -e do bar >/dev/null 2>&1
seed_picture_project || { result "seed a Studio project" 0; echo "VISLAB_KNOBFOLLOW: $PASSN passed, $FAILN failed"; exit 1; }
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

# its drawer: a long-press on the visualiser's own timeline bar (the editor's long-press route opens its drawer). adb
# gestures there were not reliable on this emulator (12-11: a hold on the preview opened the PICTURE's drawer; taps,
# double-taps and swipes on the bar opened nothing or the picture's), so the probe reports the bar's rectangle and holds
# it through Studio's own touch path (stream: one point repeated for ~0.9 s).
dump vis_drawer
if ! has "=Style"; then
    adb logcat -c
    adb shell am broadcast -n "$PF" -e do bar >/dev/null 2>&1
    settle 2
    RECT=$(adb logcat -d -s PuppetFinger:I | grep -o "PF bar waveform id=[^ ]* rect=[0-9.,-]*" | tail -1 | sed 's/.*rect=//')
    echo "visualiser bar: ${RECT:-not reported}"
    if [ -n "$RECT" ]; then
        IFS=, read -r L T R B <<< "$RECT"
        CX=$(( (L + R) / 2 )); CY=$(( (T + B) / 2 ))
        PTS=""; for i in $(seq 1 14); do PTS="${PTS}${PTS:+_}$CX,$CY"; done
        adb shell am broadcast -n "$PF" -e do stream -e pts "$PTS" -e every 70 >/dev/null 2>&1
        settle 4
    fi
fi
shot vis_held; list vis_held
ok=0
for n in "=Style" "Style"; do if tap_text "$n" >/dev/null 2>&1; then ok=1; break; fi; done
dump style_check; has "Style" && ok=1   # the drawer may open on Style already
has "Sound City" && ok=1             # or the tab's own looks are already in sight
settle 3
result "the visualiser's Style tab" $ok
shot style_tab; list style_tab 90
# the drawer opens folded to its header with "MORE" over its grip (run 48813467598). ObjectDrawer's grip: a tap while
# MORE shows (or while collapsed) unfolds it; only without MORE does a tap close it. So tap the grip only when MORE shows.
dump unfold
if ! has "Sound City" && has "MORE"; then
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Drag to resize, tap to close")
    [ -n "$xy" ] && { tap $xy; settle 3; }
fi
dump unfold; shot unfolded
# scrolls stay INSIDE the drawer: from just above its grip (the grip is its bottom edge) upward
GY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Drag to resize, tap to close" | awk '{print $2}')
GY=${GY:-1100}; SY=$((GY - 120)); EY=$((GY - 620)); [ $EY -lt 220 ] && EY=220
echo "drawer grip at y=$GY; scroll $SY -> $EY"

# a VisLab look (a built-in one by name); scroll the drawer if it is not in sight
ok=0
for i in 1 2 3 4; do
    dump look_try
    for n in "Sound City" "Northern Lights" "Halo Drop" "Disco Ocean"; do
        if has "$n"; then tap_text "$n" >/dev/null 2>&1; ok=1; echo "picked look $n"; break; fi
    done
    [ "$ok" = 1 ] && break
    swipe 540 $SY 540 $EY 400; settle 2   # inside the drawer
done
settle 4
result "picked a VisLab look" $ok
shot look_picked; list look_picked 90

ok=0
for i in 1 2 3 4 5 6; do
    dump row_try
    if has "A knob follows"; then ok=1; break; fi
    swipe 540 $SY 540 $EY 400; settle 2   # inside the drawer
done
result "the \"A knob follows\" row is there" $ok
shot follow_row; list follow_row 120

ok=0
if tap_text "An object" >/dev/null 2>&1; then ok=1; fi
settle 3
dump knob_menu
for n in "React" "Fade" "Size" "Speed"; do has "$n" || ok=0; done
result "its pill lists the look's knobs (React, Fade, Size, Speed)" $ok
shot knob_menu; list knob_menu 60

ok=0
if tap_text "=Size" >/dev/null 2>&1 || tap_text "Size" >/dev/null 2>&1; then settle 3; dump obj_menu; has "Image: Across" && ok=1; fi
result "Size lists the picture (Image) with Across / Up / Size / Turn" $ok
shot obj_menu; list obj_menu 60

# PREVIEW-1: the look chips show a still of each look (LookStripPictures logs each still: drawn / no picture / cannot draw / no answer)
adb logcat -d -s LookStripPictures:I > "$OUT/lookstrip.txt"; cat "$OUT/lookstrip.txt" | tail -12
ok=0; grep -q ": drawn " "$OUT/lookstrip.txt" && ok=1
result "the look chips show stills of the looks" $ok
ok=0
adb logcat -c
if tap_text "Image: Across"; then
    for i in 1 2 3 4 5; do
        settle 1
        LINE=$(adb logcat -d -s VisKnobFollow:I | grep "follows" | tail -1)
        [ -n "$LINE" ] && break
    done
    echo "bake log: $LINE"
    # the picture never moves, so the bake must answer STILL (0): nothing written
    case "$LINE" in *"vis_size follows Image across: 0"*) ok=1;; esac
fi
dump after_pick; has "nothing to follow" && echo "the 'nothing to follow' banner is on screen"
result "picking Size -> Image: Across reaches the bake, which finds the still picture has nothing to follow" $ok
shot after_pick; list after_pick 80

adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then result "no crash" 0; else result "no crash" 1; fi
echo "VISLAB_KNOBFOLLOW: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
