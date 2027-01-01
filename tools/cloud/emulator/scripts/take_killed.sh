# Never lose a take: the app is killed in the middle of a take, as a phone does when it runs out of memory, once with each
# recorder (camera, two cameras, screen). Afterwards the film must be in its place and play up to a few seconds before the
# kill, the app must no longer say that it is filming, the person must be told, and another take must be possible.
# The real recorders, through the debug door (FieldTakeProbe). The films are deleted at the end. Emulator only.
# VERDICT lines: self-check kill, self-check crash; then for each death that works and each of camera, two, screen:
# in a take at the death, killed, stopped for good, film, plays, not filming, told, library looks again, next take, no other fault; and two INFO
# lines for what a wrong note costs that this walk cannot reach.
# Which recorder films: RECORDER=old (the default, what a person gets who never touched the tick) or ours (take_killed_ours.sh).
# Each round asks the app which recorder woke, and fails when it was the other one.
RECORDER=${RECORDER:-old}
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
# sizes: the bytes of every film of this round, in one line; cams: how often the app has opened a camera since the log was cleared
sizes() { local f out=""; while IFS= read -r f; do [ -n "$f" ] && out="$out$(adb shell "stat -c %s '$f'" | tr -d '\r') "; done < <(films); echo "${out:-none}"; }
cams() { adb logcat -d | grep -c "Camera [0-9]*: Opened. Client: $PKG"; }
# kill_app <pid>: the way the phone does it, no goodbye. Says how it was done, or "no" when the process is still there:
# a walk that goes on after a kill that did not happen proves nothing (it did, once: every line after it was worthless).
# Two deaths, which may leave different things behind: "kill" is the system taking the process away (as when memory runs
# out), "crash" is the app dying of a fault of its own (am crash). Never am force-stop: that also stops the app from
# being woken again, which a kill does not.
kill_app() {
    local pid=$1 death=${2:-kill} how
    if [ "$death" = crash ]; then
        adb shell am crash "$PKG" >/dev/null 2>&1; sleep 3
        case " $(alive) " in *" $pid "*) echo no; return 1 ;; *) echo "am crash"; return 0 ;; esac
    fi
    for how in "run-as $PKG kill -9 $pid" "su 0 kill -9 $pid" "su root kill -9 $pid" "ADB-ROOT kill -9 $pid"; do
        case "$how" in
            ADB-ROOT*) adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; adb shell "kill -9 $pid" >/dev/null 2>&1; how="adb root, kill -9 $pid" ;;
            *) adb shell "$how" >/dev/null 2>&1 ;;
        esac
        sleep 2
        case " $(alive) " in *" $pid "*) ;; *) echo "$how"; return 0 ;; esac
    done
    echo no; return 1
}
# self_check <death>: the idle app is made to die that way and its process number must change. Without this the walk
# once reported on kills that never happened.
self_check() {
    local death=$1 pid how now
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 5
    pid=$(alive); [ -n "$pid" ] || { ok "self-check $death" no "the app has no process to end"; return 1; }
    how=$(kill_app "$pid" "$death"); now=$(alive)
    if [ "$how" = no ]; then ok "self-check $death" no "the idle app (process $pid) is still there: this emulator cannot do a $death"; return 1; fi
    ok "self-check $death" yes "the idle app's process $pid is gone ($how); now: '${now:-none}'"
    adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1      # a "has stopped" window, if the phone shows one
    return 0
}

# round <name> <step that starts it> <death> <recorder: old, ours or session>
round() {
    local r="$1 $3" on=$2 death=$3 rec=$4 again=${5:-} woke want i f n=0 last=0 total=0 bad=0 pid how list faults began ran size0 size1 cams0 cams1 looks0 looks1 name taking ended
    local tag="$1_$3"
    echo "######## $r"
    adb shell "touch $FILES/TEST_mark"; sleep 1; adb logcat -c
    step begin --es what plain --es recorder "$rec" | grep -q "field: ok begin" || { ok "$r film" no "the probe would not begin"; return; }
    step "$on" >/dev/null
    began=$(date +%s)
    for i in $(seq 1 25); do   # until film is being written
        f=$(films | head -1); [ -n "$f" ] && [ "$(adb shell "stat -c %s '$f'" | tr -d '\r')" -gt 100000 ] && break; sleep 1
    done
    # Asked early on: the question opens the app's door, and then the Library looks at the film. Asked right before the death, the
    # film would be known already as it is at its end, and there would be nothing new left to find afterwards.
    woke=$(step woke | grep -o "woke .*, camera work [a-z]*")
    settle 12
    # A take that has ended by itself before the death (this emulator's camera can stop) shows nothing about a death in a take.
    taking=$(filming); ended=$(adb logcat -d | grep -oE "RecorderSays.*(dual_camera_lost|record_did_not_start|record_picture_gone|camera_lost)" | head -1)
    # The emulator's own made-up camera sometimes gives no picture for 10 s and is then taken away by Android. That is not the
    # app: the round is begun again, once, and says so. Any other end of the take, and a second one, is a FAIL.
    if [ -n "$ended" ] && [ -z "$again" ] && adb logcat -d | grep -q "FakeCamera.*Sensor sync timed out"; then
        say "INFO $r: the emulator's camera gave no picture for 10 s and the take was ended ($ended); the round is begun again"
        adb logcat -d > "$OUT/log_${tag}_stalled.txt"
        step end | grep -E "back|NOT"; mapfile -t list < <(films); for f in "${list[@]}"; do adb shell "rm -f '$f'"; done
        round "$1" "$2" "$3" "$4" again; return
    fi
    want="woke $rec, camera work old"; [ "$rec" = session ] && want="woke ours, camera work ours"
    ok "$r filmed with the recorder meant" "$([ "$woke" = "$want" ] && echo yes)" "meant '$want', the app says '$woke'"
    ok "$r in a take at the death" "$([ "$taking" = yes ] && [ -z "$ended" ] && echo yes)" "the app said it films just before: $taking${ended:+; the take had been ended by the recorder: $ended}"
    pid=$(alive); how=$(kill_app "$pid" "$death")
    if [ "$how" = no ]; then
        ok "$r killed" no "process $pid is still there after the $death: nothing after this was looked at"
        step end | grep -E "back|NOT"; mapfile -t list < <(films); for f in "${list[@]}"; do adb shell "rm -f '$f'"; done
        return
    fi
    ran=$(( $(date +%s) - began ))
    ok "$r killed" yes "process $pid gone ($how) about $ran s after the take was asked for, $(films | wc -l) file(s) there"
    # Nothing may film on unseen: for a minute after the death the film must not grow and no camera may be opened.
    looks0=$(adb logcat -d | grep -c "takes: [1-9][0-9]* new or changed")
    sleep 3; size0=$(sizes); cams0=$(cams)
    settle 57; size1=$(sizes); cams1=$(cams)
    ok "$r stopped for good" "$([ "$size0" = "$size1" ] && [ "$cams0" = "$cams1" ] && echo yes)" \
        "the film's bytes 3 s and 60 s after the death: $size0 and $size1; cameras opened by the app in between: $((cams1 - cams0))"
    echo "a minute later, nobody touched the phone: process '$(alive)', the app says it films: $(filming)"
    adb shell dumpsys notification --noredact | tr -d '\r' | grep -oE "android\.(title|text)=String \([^)]*\)" | sort -u | head -8
    mapfile -t list < <(films)                    # the films' names have spaces in them
    for f in "${list[@]}"; do
        n=$((n + 1)); adb pull "$f" "$OUT/${tag}_$n.mp4" >/dev/null 2>&1
        [ -s "$OUT/${tag}_$n.mp4" ] || { ok "$r film" no "the film $(basename "$f") could not be fetched from the phone"; return; }
        last=$(ffprobe -v error -select_streams v:0 -show_entries packet=pts_time -of csv=p=0 "$OUT/${tag}_$n.mp4" 2>/dev/null | grep -E '^[0-9.]+' | sort -n | tail -1)
        say "INFO $r sound: pictures to ${last:-nothing} s, sound to $(ffprobe -v error -select_streams a:0 -show_entries packet=pts_time -of csv=p=0 "$OUT/${tag}_$n.mp4" 2>/dev/null | grep -E '^[0-9.]+' | sort -n | tail -1) s in file $n"
        # Two pictures with one time stamp are noted by the player and are no fault of a cut-off film; everything else counts.
        ffmpeg -v error -i "$OUT/${tag}_$n.mp4" -f null - 2>&1 | grep -v -e "non monotonically increasing dts" -e "Last message repeated" > "$OUT/${tag}_${n}_decode.txt"
        [ -s "$OUT/${tag}_${n}_decode.txt" ] && bad=$((bad + 1))
        total=$(python3 -c "print(round($total + float('${last:-0}'), 2))")
        echo "file $n: $(basename "$f"), $(stat -c %s "$OUT/${tag}_$n.mp4") bytes, pictures to ${last:-nothing} s, $(wc -l < "$OUT/${tag}_${n}_decode.txt") complaints when played"
        rm -f "$OUT/${tag}_$n.mp4"                  # whatever was in front of the camera is copied nowhere
    done
    ok "$r film" "$(python3 -c "print('yes' if $total >= 8 else 'no')")" "$total s kept in $n file(s) of a take that died about $ran s after it was asked for"
    ok "$r plays" "$([ "$n" -gt 0 ] && [ "$bad" = 0 ] && echo yes)" "$bad of $n file(s) with complaints from the player"
    # the person opens the app again
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 8
    ok "$r not filming" "$([ "$(filming)" = no ] && echo yes)" "after the app is opened again it says it films: $(filming)"
    adb logcat -d | grep -q "RecorderSays.*record_cut_short" && i=yes || i=no; ok "$r told" $i "told that the take was cut short: $i"
    # What the wrong note costs a person. The Library: it does not look at the app's own folders while a take is said to
    # be going on, so the film of the cut-off take is not found.
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library >/dev/null; settle 12
    looks1=$(adb logcat -d | grep -c "takes: [1-9][0-9]* new or changed")
    name=$(basename "${list[0]:-nothing}" .mp4)
    adb shell uiautomator dump /sdcard/TEST_ui.xml >/dev/null 2>&1; adb shell cat /sdcard/TEST_ui.xml 2>/dev/null | grep -qF "$name" && i=yes || i=no
    ok "$r library looks again" "$([ "$looks1" -gt "$looks0" ] || [ "$i" = yes ] && echo yes)" \
        "between the death and the Library being open it found new films $((looks1 - looks0)) time(s); the cut-off film's name on its screen: $i"
    say "INFO $r two cameras refused: NOT REACHED by this walk. The refusal is in the Capture screen's button; the walk begins takes through the debug door, which does not ask the note."
    say "INFO $r remote says it films: NOT REACHED by this walk. Remote's answer is read over the network from another device; this emulator has none."
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 4
    step end | grep -E "back|NOT"
    step begin --es what plain --es recorder "$rec" | grep -q "field: ok begin" && i=yes || i=no; ok "$r next take" $i "another take can begin: $i"
    step end | grep -E "back|NOT"
    mapfile -t list < <(films); for f in "${list[@]}"; do adb shell "rm -f '$f'"; done
    adb logcat -d > "$OUT/log_$tag.txt"
    adb logcat -d -b crash > "$OUT/crash_$tag.txt"; faults=$(grep -c "FATAL EXCEPTION" "$OUT/crash_$tag.txt")
    [ "$death" = crash ] && i=1 || i=0
    ok "$r no other fault" "$([ "$faults" -le "$i" ] && echo yes)" "$faults fault(s) of the app in the phone's crash log, $i made by the walk"
}

adb shell mkdir -p "$FILES"
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p; done
adb shell appops set "$PKG" PROJECT_MEDIA allow
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
through_intro; settle 5
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room settings >/dev/null; settle 5
adb logcat -G 16M

DEATHS=""
self_check kill && DEATHS="kill"
self_check crash && DEATHS="$DEATHS crash"
[ -n "$DEATHS" ] || say "FAIL walk: this emulator can neither kill nor crash the app; a take cut off is proven on a real phone only"
for d in $DEATHS; do
    round camera cam-on "$d" "$RECORDER"
    [ "$RECORDER" = ours ] && round camera-session cam-on "$d" session       # our own camera work, which only a test turns on
    round two two-on "$d" "$RECORDER"
    round screen screen-on "$d" "$RECORDER"
done

adb shell rm -f "$FILES/TEST_mark"
say "INFO script done"
