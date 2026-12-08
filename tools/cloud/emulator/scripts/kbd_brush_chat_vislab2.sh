# Row 115 in VisLab, second try: open the chat through the probe, give the emulator much longer to draw it, and read
# where the panel is from the probe when the screen reader gets no quiet moment.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
state() { probe --es do state; adb logcat -d -s JoybotProbe:I | grep 'PROBE state' | tail -1 | sed 's/.*PROBE state//'; }

through_intro
settle 3
big_heap
adb logcat -c

probe --es do watch
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" >/dev/null
settle 30
shot room_vislab
probe --es do joybot
settle 40
st=$(state)
say "vislab: $st"
shot chat_vislab
xy=$(box_point id:chat_input)
if [ -z "$xy" ]; then
    xy=$(echo "$st" | python3 -c "
import re, sys
m = re.search(r'panel=\[(-?\d+),(-?\d+),(-?\d+),(-?\d+)\]', sys.stdin.read())
if m:
    l, t, r, b = map(int, m.groups())
    if b > 100: print((l + r) // 2, b - 60)
")
    say "vislab: box not readable, tapping $xy"
fi
if [ -n "$xy" ]; then
    adb shell input tap $xy
    settle 15; note_kbd row115_vislab_15s
    settle 30; note_kbd row115_vislab_45s
    say "vislab typing: $(state)"
fi
adb logcat -d | grep -E "dequeueBuffer|reserveNext|ANR in|FATAL|lowmemorykiller" | tail -20 > "$OUT/logcat_draw.txt"

finish_script
exit 0
