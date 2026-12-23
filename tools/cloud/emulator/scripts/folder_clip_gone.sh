# JF-gone: another app takes a clip out of the Joy Creator folder, moves one, or the whole folder goes away. Studio's next
# save copies the missing one again, finds the moved one (no second copy), and forgets nothing while the folder is away.
. "$HERE_LIB/lib_edge_studio.sh"
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
D=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p $D; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || { say "FAIL no folder could be chosen"; exit 1; }
vid gonea 640x360 6; vid goneb 640x360 9
proj TEST-gone '{"clips":[c("gonea",6000),c("goneb",9000,1)]}'
clips() { adb shell "find $D -name '*.mp4' -size +1k" | tr -d '\r' | sort; }
n_of() { clips | grep -c . ; }
copies() { adb logcat -d -s StudioMirror:* | grep -c "folder copy of TEST-gone took"; }
# quiet: no folder copy for 15 s, so the next one counted belongs to the next edit and not to the last one
quiet() {
    local was i; was=$(copies)
    for i in $(seq 1 8); do sleep 15; [ "$(copies)" = "$was" ] && return 0; was=$(copies); done
    say "FAIL the folder copies never went quiet"
}
# save_now: one edit (a title, then its Undo and Redo in turn), and wait for the folder copy that follows it
E=0
save_now() {
    local was i; was=$(copies); E=$((E + 1))
    if [ $E = 1 ]; then tap_text tool_text_icon >/dev/null 2>&1; settle 4; key 4; settle 2; tap 1033 38; settle 3
    elif [ $((E % 2)) = 0 ]; then tap_text btn_undo >/dev/null 2>&1
    else tap_text btn_redo >/dev/null 2>&1; fi
    for i in $(seq 1 30); do sleep 3; [ "$(copies)" -gt "$was" ] && break; done
    [ "$(copies)" -gt "$was" ] && echo "  edit $E: the folder copy ran" || echo "  edit $E: no folder copy ran"
    adb logcat -d -s StudioMirror:* | tail -2 | cut -c1-200
}
open_studio TEST-gone; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; settle 4
in_studio || { say "FAIL Studio did not stay open (look for a 16 MB heap in logcat.txt)"; exit 1; }
adb logcat -c
save_now; shot g_saved; clips
[ "$(n_of)" = 2 ] && r=1 || r=0; yes_no "both clips are in the folder after the first save ($(n_of) there)" $r
A=$(clips | head -1); B=$(clips | tail -1); sa=$(adb shell stat -c %s "'$A'" | tr -d '\r')

quiet; echo "--- another app deletes $A"
adb shell rm -f "'$A'"; [ "$(n_of)" = 1 ] || say "FAIL the walk could not delete the clip"
save_now; clips
now=$(clips | while read -r f; do adb shell stat -c %s "'$f'" </dev/null | tr -d '\r'; done | grep -c "^$sa$")
[ "$(n_of)" = 2 ] && [ "$now" = 1 ] && r=1 || r=0; yes_no "a deleted clip is copied there again at the next save, whole" $r

quiet; echo "--- another app moves $B"
adb shell mkdir -p $D/Holiday; adb shell mv "'$B'" "$D/Holiday/"
save_now; clips
[ "$(n_of)" = 2 ] && clips | grep -q Holiday && r=1 || r=0; yes_no "a moved clip is found where it went and not copied twice ($(n_of) there)" $r

quiet; echo "--- the whole folder goes away and comes back"
adb shell mv $D /sdcard/Documents/Elsewhere
save_now; shot g_away; in_studio && r=1 || r=0; yes_no "Studio goes on without the folder" $r
j=$(project_json TEST-gone | python3 -c 'import json,sys; print(len(json.load(sys.stdin)["timeline"]["clips"]))' 2>/dev/null); [ "$j" = 2 ] && r=1 || r=0; yes_no "the project is still saved inside the app" $r
s=$(adb shell "run-as $PKG ls files/faditor/projects/TEST-gone" | grep -c mp4); [ "$s" = 2 ] && r=1 || r=0; yes_no "the app's own two clips are untouched" $r
adb shell ls -R $D 2>/dev/null | head -5
adb shell rmdir $D 2>/dev/null; adb shell mv /sdcard/Documents/Elsewhere $D
save_now; clips
[ "$(n_of)" = 2 ] && r=1 || r=0; yes_no "the folder back: its clips are known again, none copied twice ($(n_of) there)" $r
calm "the whole walk"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
