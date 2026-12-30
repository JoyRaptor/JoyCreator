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

# ---- the move: a tween on a frame, then play it
tap_text "Frame 1." >/dev/null; settle 2
hold_text "Add a frame" 1300; settle 3; tap_text "Tween to next frame" >/dev/null || say "STEP no tween row"; settle 4
probe 04_tween
tap_text "=Play" >/dev/null || tap_text "Play" >/dev/null || say "STEP no play button"; settle 8; probe 05_playing
tap_text "=Pause" >/dev/null || tap_text "Pause" >/dev/null || tap_text "Stop" >/dev/null; settle 3

# ---- into Studio
open_export() { tap_text "Joybot" >/dev/null; settle 3; tap_text "Files:" >/dev/null || tap_text "Files" >/dev/null; settle 2; tap_text "Export…" >/dev/null; settle 3; }
# The board's own Export chip can sit under the tool strip on a narrow screen, so go by Joybot.
tap_text "Joybot" >/dev/null || say "STEP no Joybot"; settle 4; shot joybot; listing joybot 40
tap_text "Files:" >/dev/null || tap_text "Files" >/dev/null || say "STEP no Files"; settle 3; shot files
tap_text "Export…" >/dev/null || say "STEP no Export row"; settle 4; shot export_menu; listing export_menu 40
tap_text "Choose a format" >/dev/null; settle 3; shot formats; listing formats 40; tap_text "Send to Studio" >/dev/null || say "STEP no Send to Studio"; settle 3; shot chosen; listing chosen 40
tap_text "Export Animation" >/dev/null || say "STEP no Export button on the sheet"
# the note about the paper is up for a few seconds only: take its offer as soon as it can be read, then undo
# the note is up for a few seconds: press its button the moment it can be read, then look, then undo
take() { for i in $(seq 1 60); do dump note; if grep -q "the paper" /tmp/ui.xml; then
        tap_text "the paper" >/dev/null; settle 4; listing "$1_listing" 60; shot "$1_tapped"; tap_text btn_undo >/dev/null; settle 4; shot "$1_undone"
        say "STEP $1: $(adb logcat -d | grep -cE 'drawing paper: (hidden|shown)') paper presses so far"; return 0; fi
    sleep 1; done; return 1; }
take first || say "STEP no paper note on landing"
listing after_send 60; probe 06_sent_to_studio

# ---- a title and a song
tap_text "=Got it" >/dev/null; settle 1
# Studio draws full screen, so uiautomator's bounds are cut off there: the Add button is tapped by position.
add() { adb shell input tap $((W * 7 / 100)) $((H - 110)); settle 4; }
add; listing add_menu 80; probe 07_add_menu
tap_text "Music or sound" >/dev/null || say "STEP no Music or sound"; settle 3; tap_text "Browse device" >/dev/null; settle 5; listing audio_menu 60; probe 10_audio_menu
tap_text "=Files" >/dev/null || tap_text "From files" >/dev/null || tap_text "Import" >/dev/null; settle 6
if ! has "teen_song_TEST"; then tap_text "Show roots" >/dev/null; settle 2; tap_text "Downloads" >/dev/null; settle 3; fi
tap_text "teen_song_TEST" >/dev/null || say "STEP song not found in the picker"; settle 10; listing after_song 60; probe 11_song_added
# the title: the Text tool is on the bottom row once nothing is held; tap an empty lane to let go
adb shell input tap $((W * 25 / 100)) $((H * 64 / 100)); settle 3; listing toolbar 60
for i in 1 2 3 4; do has "tool_text" && break; adb shell input swipe $((W * 85 / 100)) $((H - 110)) $((W * 25 / 100)) $((H - 110)) 300; settle 2; done
tap_text "tool_text" >/dev/null || say "STEP no Text tool"; settle 5; listing title_room 60; shot title_tool
adb shell input text "My%sfirst%scartoon"; settle 3; probe 08_title_typing
key 4; settle 2; key 4; settle 4; listing titled 60; shot title_closed; probe 09_titled

# ---- export and share
tap_text btn_export >/dev/null || tap_text "=Export" >/dev/null || say "STEP no export button"; settle 6; listing export_dialog 60; probe 12_export_dialog
tap_text "Export now" >/dev/null || tap_text "Export Now" >/dev/null || say "STEP no Export now"
t0=$SECONDS; for i in $(seq 1 25); do settle 8; has "=Share" && break; done
say "STEP export waited $((SECONDS - t0)) s"; probe 13_exported
tap_text "=Share" >/dev/null || say "STEP no Share after export"; settle 8; listing share_sheet 30; probe 14_share
key 4; settle 3
# back to the drawing: still there?
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 20
listing back 60
probe 15_back_to_drawing
# send the drawing again, into the film already made: there is something under it now, so it stays see-through
has "Open saved drawing" && { say "STEP the drawing says its last save did not finish"; shot save_not_finished; tap_text "Open saved drawing" >/dev/null; settle 8; }
tap_text "Joybot" >/dev/null; settle 4; tap_text "Files:" >/dev/null || tap_text "Files" >/dev/null; settle 3; tap_text "Export…" >/dev/null || say "STEP no Export row again"; settle 4
tap_text "Whole drawing" >/dev/null || say "STEP no Whole drawing"; settle 3; shot second_menu; listing second_menu 40
tap_text "Send to Studio" >/dev/null || say "STEP no Send to Studio row"; settle 15; shot where_to; listing where_to 30
tap_text "Animation" >/dev/null || tap_text "My" >/dev/null || say "STEP no project to choose"
take second || say "STEP no paper note the second time"; shot second_landing
probe 16_into_the_film
adb shell 'find /sdcard/Documents/JoyCreatorTest /sdcard/Download /sdcard/Movies -type f -exec ls -l {} \;' 2>/dev/null | tr -d '\r' > "$OUT/files.txt"; cat "$OUT/files.txt"
adb logcat -d | grep -E "OutOfMemory|lowmemorykiller|Low on memory|JoyBrushSave.*too little" | tail -20 > "$OUT/memory_lines.txt"; cat "$OUT/memory_lines.txt"
say "DONE teen evening: $(grep -c '^FAULT' "$RES") faults"
