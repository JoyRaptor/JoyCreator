# A drawing sent to Studio and its paper: into a new film (comes on its paper, "Hide the paper"), then into that
# film again (see-through, "Show the paper"). Each button is pressed and undone. Animations are off so the note reads.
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
through_intro; settle 3
choose_folder || say "STEP choose_folder stopped early"
settle 3
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind animation --es jb_ratio 4:3 >/dev/null
settle 20
pen $(px 30) $(py 42) $(px 70) $(py 50) 350; settle 3; shot 01_board
open_export() { tap_text "Joybot" >/dev/null; settle 4; tap_text "Files:" >/dev/null || tap_text "Files" >/dev/null; settle 3; tap_text "Export…" >/dev/null || say "STEP no Export row"; settle 4; }
# $1 name, $2 the button's words
take() { for i in $(seq 1 90); do rm -f /tmp/ui.xml; dump note; if grep -q "text=\"$2\"" /tmp/ui.xml 2>/dev/null; then
        read -r bx by <<< "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=$2" 0)"; adb shell input tap "$bx" "$by"; say "STEP $1: pressed $2 at $bx,$by"; settle 5; shot "$1_tapped"; listing "$1_after" 60; tap_text btn_undo >/dev/null; settle 5; shot "$1_undone"
        say "STEP $1: $(adb logcat -d | grep -cE 'drawing paper: (hidden|shown)') paper presses, $(adb logcat -d | grep -cE 'Undone \(action\): (Hide|Show) the paper') undone"; return 0; fi
    sleep 1; done; shot "$1_none"; say "STEP $1: no paper note"; return 1; }
open_export; tap_text "Choose a format" >/dev/null; settle 3; tap_text "Send to Studio" >/dev/null || say "STEP no Send to Studio"; settle 3; shot 02_sheet
tap_text "Export Animation" >/dev/null || say "STEP no Export button on the sheet"
take first "Hide the paper"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 15
has "Open saved drawing" && { tap_text "Open saved drawing" >/dev/null; settle 8; }
open_export; tap_text "Whole drawing" >/dev/null || say "STEP no Whole drawing"; settle 3
tap_text "Send to Studio" >/dev/null || say "STEP no Send to Studio row"; settle 12; shot 03_where
shot 04_list; listing where 40; tap_text "=Animation" >/dev/null || say "STEP no project to choose"
take second "Show the paper"
say "DONE paper"
