# The drawing half of jb_teen, saving the drawing after each step: which step leaves lines with no saved look?
# A teenager's evening on a small cheap phone (12-23, run on phonelow): ten layers, twelve frames, a move, into
# Studio with a song and a title, export and share, and the app is never restarted by the walk. At every step it
# notes memory, the share of late frames and anything that closed or stopped answering; the pictures say the rest.
. "$HERE_LIB/lib_owed.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
C0=0; A0=0; P0=""
probe() {   # <name>
    local mem jank pid n a
    mem=$(adb shell dumpsys meminfo "$PKG" | grep -m1 -E "TOTAL( PSS)?:? " | tr -s ' ' | tr -d '\r')
    jank=$(adb shell dumpsys gfxinfo "$PKG" | grep -m1 "Janky frames" | tr -d '\r'); adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1
    pid=$(adb shell pidof "$PKG" | tr -d '\r')
    say "PROBE $1: pid ${pid:-none} | ${mem:-no meminfo} | ${jank:-no frames}"
    [ -n "$P0" ] && [ "$pid" != "$P0" ] && say "FAULT $1: the app is not the same run any more (pid $P0 -> ${pid:-none})"
    P0="$pid"
    n=$(adb logcat -d -b crash | grep -c "FATAL EXCEPTION"); [ "$n" -gt "$C0" ] && { say "FAULT $1: CRASH"; adb logcat -d -b crash | grep -A14 "FATAL EXCEPTION" | tail -30; }; C0=$n
    a=$(adb logcat -d | grep -c "ANR in $PKG"); [ "$a" -gt "$A0" ] && say "FAULT $1: not responding (ANR)"; A0=$a
    shot "$1"
    say "LOOKS $1: $(adb logcat -d | grep -c 'no saved look') refusals so far"
    home
}
# home: send the room to the back so it saves, keep a copy of the drawing, come back
home() {
    adb shell input keyevent 3; settle 8
    adb exec-out run-as "$PKG" sh -c 'f=$(find files -name "current.joybrush" | head -1); cat "$f"' > "$OUT/drawing_$SHOTN.joybrush"
    say "SAVED drawing_$SHOTN.joybrush $(stat -c %s "$OUT/drawing_$SHOTN.joybrush") bytes, $(adb logcat -d | grep -c 'no saved look') refusals"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 8
}
pen() { adb shell input stylus swipe "$1" "$2" "$3" "$4" "${5:-300}"; }
W=$(adb shell wm size | tail -1 | grep -o '[0-9]*x' | tr -d x); H=$(adb shell wm size | tail -1 | grep -o 'x[0-9]*' | tr -d x)
px() { echo $((W * $1 / 100)); }; py() { echo $((H * $1 / 100)); }
say "STEP screen ${W}x${H}, heap $(adb shell getprop dalvik.vm.heapsize | tr -d '\r')"

adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
python3 - <<'PY'
import math, struct, wave
w = wave.open("/tmp/teen_song.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(22050)
w.writeframes(b"".join(struct.pack("<h", int(9000 * math.sin(i * 2 * math.pi * (220 + 110 * ((i // 5512) % 4)) / 22050))) for i in range(22050 * 20)))
w.close()
PY
adb push /tmp/teen_song.wav /sdcard/Download/teen_song_TEST.wav >/dev/null
through_intro; settle 3
choose_folder || say "STEP choose_folder stopped early"
settle 3

# ---- draw: an animation board, ten layers
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind animation --es jb_ratio 4:3 >/dev/null
settle 20; probe 01_board
has "Add a layer above" || { tap_text "=Layers" >/dev/null; settle 3; }
for i in $(seq 1 10); do
    [ "$i" -gt 1 ] && { tap_text "Add a layer above" >/dev/null || say "FAULT no add-layer button at layer $i"; settle 2; }
    pen $(px 25) $(py $((28 + i * 3))) $(px 70) $(py $((32 + i * 3))) 350; settle 2
done
dump layers; say "STEP layer rows on screen $(grep -o 'tap to paint on it' /tmp/ui.xml | wc -l)"
probe 02_ten_layers
tap_text "=Layers" >/dev/null; settle 3

# ---- animate: twelve frames, a ball that travels
for i in $(seq 1 11); do
    tap_text "Add a frame" >/dev/null || { say "FAULT no add-frame button at frame $((i + 1))"; break; }
    settle 3
    x=$((18 + i * 5)); pen $(px $x) $(py 55) $(px $((x + 6))) $(py 58) 250; settle 2
done
dump frames; say "STEP last frame cell shown: $(grep -o 'content-desc="Frame [0-9]*' /tmp/ui.xml | grep -o '[0-9]*$' | sort -n | tail -1)"
probe 03_twelve_frames

adb logcat -d | grep -m3 -B3 "no saved look" > "$OUT/refusal.txt"; cat "$OUT/refusal.txt" | head -20
say "DONE lines"
