# Never lose a take: the app is killed in the middle of a take, as a phone does when it runs out of memory, once with each
# recorder (camera, two cameras, screen). Afterwards the film must be in its place and play up to a few seconds before the
# kill, the app must no longer say that it is filming, the person must be told, and another take must be possible.
# The real recorders, through the debug door (FieldTakeProbe). The films are deleted at the end. Emulator only.
# VERDICT lines, for each of camera, two, screen: killed, film, plays, not filming, told, next take; then crash.
. "$HERE_LIB/lib_owed.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
ok() { if [ "$2" = yes ]; then say "PASS $1: $3"; else say "FAIL $1: $3"; fi; }
FILES="/sdcard/Android/data/$PKG/files"
in_app() { adb shell "run-as $PKG sh -c '$1'" 2>/dev/null | tr -d '\r'; }
# step <what> ...: one step of the probe; prints its answers
step() {
    local what=$1 i; shift
    adb logcat -d -s FieldTake > /tmp/f0; local had; had=$(grep -c "field: \(ok\|failed\) $what" /tmp/f0)
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room field-take --es do "$what" "$@" >/dev/null
    for i in $(seq 1 60); do
        adb logcat -d -s FieldTake > /tmp/f1
        [ "$(grep -c "field: \(ok\|failed\) $what" /tmp/f1)" -gt "$had" ] && break; sleep 1
    done
    diff /tmp/f0 /tmp/f1 | grep -o "field: .*" | tr -d '\r' | tee -a "$OUT/steps.txt"
}
# is <setting>: yes when the app's own notes say so
is() { in_app "cat shared_prefs/app_prefs.xml" | grep -q "name=\"$1\" value=\"true\"" && echo yes || echo no; }
filming() { [ "$(is is_recording_in_progress)" = yes ] || [ "$(is pref_is_screen_recording_in_progress)" = yes ] && echo yes || echo no; }
films() { adb shell "find $FILES -name '*.mp4' -newer $FILES/TEST_mark" 2>/dev/null | tr -d '\r' | sort; }
alive() { adb shell pidof "$PKG" | tr -d '\r'; }
# kill_app <pid>: the way the phone does it, no goodbye. Says how it was done, or "no" when the process is still there:
# a walk that goes on after a kill that did not happen proves nothing (it did, once: every line after it was worthless).
kill_app() {
    local pid=$1 how
    for how in "run-as $PKG kill -9 $pid" "su 0 kill -9 $pid" "su root kill -9 $pid"; do
        adb shell "$how" >/dev/null 2>&1; sleep 2
        case " $(alive) " in *" $pid "*) ;; *) echo "$how"; return 0 ;; esac
    done
    echo no; return 1
}

# round <name> <step that starts it>
round() {
    local r=$1 on=$2 i f n=0 last=0 total=0 bad=0 pid how list
    echo "######## $r"
    adb shell "touch $FILES/TEST_mark"; sleep 1; adb logcat -c
    step begin --es what plain | grep -q "field: ok begin" || { ok "$r film" no "the probe would not begin"; return; }
    step "$on" >/dev/null
    for i in $(seq 1 40); do   # until film is being written
        f=$(films | head -1); [ -n "$f" ] && [ "$(adb shell "stat -c %s '$f'" | tr -d '\r')" -gt 200000 ] && break; sleep 1
    done
    settle 20
    pid=$(alive); how=$(kill_app "$pid")
    if [ "$how" = no ]; then
        ok "$r killed" no "process $pid could not be killed on this emulator: nothing after this was looked at"
        step end | grep -E "back|NOT"; mapfile -t list < <(films); for f in "${list[@]}"; do adb shell "rm -f '$f'"; done
        return
    fi
    ok "$r killed" yes "process $pid killed ($how), $(films | wc -l) file(s) there"
    settle 25
    echo "25 s later, nobody touched the phone: process '$(alive)', the app says it films: $(filming)"
    adb shell dumpsys notification --noredact | tr -d '\r' | grep -oE "android\.(title|text)=String \([^)]*\)" | sort -u | head -8
    mapfile -t list < <(films)                    # the films' names have spaces in them
    for f in "${list[@]}"; do
        n=$((n + 1)); adb pull "$f" "$OUT/${r}_$n.mp4" >/dev/null 2>&1
        [ -s "$OUT/${r}_$n.mp4" ] || { ok "$r film" no "the film $(basename "$f") could not be fetched from the phone"; return; }
        last=$(ffprobe -v error -select_streams v:0 -show_entries packet=pts_time -of csv=p=0 "$OUT/${r}_$n.mp4" 2>/dev/null | grep -E '^[0-9.]+' | sort -n | tail -1)
        ffmpeg -v error -i "$OUT/${r}_$n.mp4" -f null - > "$OUT/${r}_${n}_decode.txt" 2>&1
        [ -s "$OUT/${r}_${n}_decode.txt" ] && bad=$((bad + 1))
        total=$(python3 -c "print(round($total + float('${last:-0}'), 2))")
        echo "file $n: $(basename "$f"), $(stat -c %s "$OUT/${r}_$n.mp4") bytes, pictures to ${last:-nothing} s, $(wc -l < "$OUT/${r}_${n}_decode.txt") complaints when played"
        rm -f "$OUT/${r}_$n.mp4"                  # whatever was in front of the camera is copied nowhere
    done
    ok "$r film" "$(python3 -c "print('yes' if $total >= 14 else 'no')")" "$total s kept in $n file(s) of a take killed at about 20 s"
    ok "$r plays" "$([ "$n" -gt 0 ] && [ "$bad" = 0 ] && echo yes)" "$bad of $n file(s) with complaints from the player"
    # the person opens the app again
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 8
    ok "$r not filming" "$([ "$(filming)" = no ] && echo yes)" "after the app is opened again it says it films: $(filming)"
    adb logcat -d | grep -q "RecorderSays.*record_cut_short" && i=yes || i=no; ok "$r told" $i "told that the take was cut short: $i"
    step end | grep -E "back|NOT"
    step begin --es what plain | grep -q "field: ok begin" && i=yes || i=no; ok "$r next take" $i "another take can begin: $i"
    step end | grep -E "back|NOT"
    mapfile -t list < <(films); for f in "${list[@]}"; do adb shell "rm -f '$f'"; done
    adb logcat -d > "$OUT/log_$r.txt"
}

adb shell mkdir -p "$FILES"
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p; done
adb shell appops set "$PKG" PROJECT_MEDIA allow
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
through_intro; settle 5
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 5
adb logcat -G 16M

round camera cam-on
round two two-on
round screen screen-on

adb shell rm -f "$FILES/TEST_mark"
adb logcat -d -b crash | tee "$OUT/crash.txt" | grep -q "$PKG" && say "FAIL crash: see crash.txt" || say "PASS crash: none"
say "INFO script done"
