# The way out when a film is still being saved minutes after Stop (CAP-stillafter): the app is ended then, as "Force stop" does, and
# opened again. Once with each recorder: what the notification says, whether taking the app away in the list of open apps ends it,
# how much of the film is lost, whether it opens in the Library and in Studio, and whether another take can be made.
# The film's closing is held up by the debug probe (FieldTakeProbe, cam-off --ei closes_ms). Films are deleted at the end. Emulator only.
# limit: 1500
. "$HERE_LIB/lib_owed.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
ok() { if [ "$2" = yes ]; then say "PASS $1: $3"; else say "FAIL $1: $3"; fi; }
FILES="/sdcard/Android/data/$PKG/files"
# The phone's own shell splits words at spaces, and a film's name has spaces: every word goes over in quotes.
door() { adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room $(printf " '%s'" "$@")" >/dev/null; }
step() {
    local what=$1 i had; shift
    adb logcat -d -s FieldTake > /tmp/f0; had=$(grep -c "field: \(ok\|failed\) $what" /tmp/f0)
    door field-take --es do "$what" "$@"
    for i in $(seq 1 60); do
        adb logcat -d -s FieldTake > /tmp/f1
        [ "$(grep -c "field: \(ok\|failed\) $what" /tmp/f1)" -gt "$had" ] && break; sleep 1
    done
    diff /tmp/f0 /tmp/f1 | grep -o "field: .*" | tr -d '\r' | tee -a "$OUT/steps.txt"
}
filming() { adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" 2>/dev/null | grep -q 'name="is_recording_in_progress" value="true"' && echo yes || echo no; }
films() { adb shell "find $FILES -name '*.mp4' -newer $FILES/TEST_mark" 2>/dev/null | tr -d '\r' | sort; }
alive() { adb shell pidof "$PKG" | tr -d '\r'; }
notice() { adb shell dumpsys notification --noredact | tr -d '\r' | grep -oE "android\.text=String \([^)]*\)" | sort -u | tr '\n' ' '; }
size() { adb shell "stat -c %s '$1'" | tr -d '\r'; }
filled() { local i; for i in $(seq 1 25); do [ "$(size "$1")" -gt 100000 ] 2>/dev/null && return 0; sleep 1; done; return 1; }

round() {
    local r=$1 f f2 name pid now counted last lost n i
    echo "######## $r"
    adb shell "touch $FILES/TEST_mark"; sleep 1; adb logcat -c
    step begin --es what plain --es recorder "$r" | grep -q "field: ok begin" || { ok "$r take" no "the probe would not begin"; return; }
    step cam-on >/dev/null
    for i in $(seq 1 25); do f=$(films | head -1); [ -n "$f" ] && break; sleep 1; done
    [ -n "$f" ] && filled "$f" || { ok "$r take" no "no film is being written"; step end; return; }
    settle 15
    counted=$(step cam-off --ei closes_ms 900000 | sed -n 's/.*stopped when \([0-9.]*\) s.*/\1/p')
    pid=$(alive); name=$(basename "$f" .mp4)
    settle 5; say "INFO $r 5 s after Stop the notification says: $(notice)"
    settle 125
    n=$(notice); shot "${r}_two_minutes"
    ok "$r still being saved" "$(echo "$n" | grep -q "Your last film is still being saved" && [ "$(alive)" = "$pid" ] && echo yes)" "two minutes after Stop the notification says: $n"
    # A person closes an app by pushing it away in the list of open apps. Does that end it?
    door settings; settle 4; adb shell input keyevent KEYCODE_APP_SWITCH; settle 3; shot "${r}_open_apps"
    swipe 540 1100 540 100 200; settle 4; shot "${r}_pushed_away"; now=$(alive)
    say "INFO $r pushed away in the list of open apps: the process $([ "$now" = "$pid" ] && echo "LIVES ON, the film stays unsaved" || echo "is gone (was $pid, now '${now:-none}')"); the notification: $(notice)"
    adb shell am force-stop "$PKG"; settle 3; now=$(alive)
    ok "$r ended" "$([ -z "$now" ] && echo yes)" "the process was $pid, now '${now:-none}'"
    adb pull "$f" /tmp/cut.mp4 >/dev/null 2>&1
    last=$(ffprobe -v error -select_streams v:0 -show_entries packet=pts_time -of csv=p=0 /tmp/cut.mp4 2>/dev/null | grep -E '^[0-9.]+' | sort -n | tail -1)
    lost=$(python3 -c "print(round(float('${counted:-0}') - float('${last:-0}'), 2))")
    ffmpeg -v error -i /tmp/cut.mp4 -f null - 2>&1 | grep -v -e "non monotonically increasing dts" -e "Last message repeated" > "$OUT/${r}_decode.txt"
    rm -f /tmp/cut.mp4
    ok "$r film kept" "$(python3 -c "print('yes' if float('${last:-0}') > 5 and $lost <= 5 else 'no')")" "$counted s were counted at Stop, the film has pictures to ${last:-nothing} s: $lost s lost; $(wc -l < "$OUT/${r}_decode.txt") complaints when played"
    # opened again
    adb logcat -c
    launch_app; settle 12; shot "${r}_opened_again"
    ok "$r told" "$(adb logcat -d | grep -q "RecorderSays.*record_cut_short" && echo yes)" "at the next start the person is told that the take was cut short"
    door library; settle 15; dump "${r}_library"; shot "${r}_library"
    ok "$r in the Library" "$(grep -qF "$name" /tmp/ui.xml && echo yes)" "a card for the film"
    tap_text "=$name" >/dev/null 2>&1; settle 6; shot "${r}_player"; dump "${r}_player"
    ok "$r opens" "$(grep -q "player_" /tmp/ui.xml && echo yes)" "the player is up; its picture is in ${r}_player"
    door studio-new --es name "saved $r" --es video "$f"; settle 20; shot "${r}_studio"
    n=$(adb shell "run-as $PKG sh -c 'grep -l \"TEST saved $r\" files/faditor/projects/*/project.json'" 2>/dev/null | tr -d '\r' | head -1)
    ok "$r in Studio" "$([ -n "$n" ] && adb shell "run-as $PKG cat $n" | tr -d ' \r\n' | grep -q '"clips":\[{' && echo yes)" "a Studio project holds it; its picture is in ${r}_studio"
    # Record again
    step end | grep -E "back|NOT"
    adb shell "touch $FILES/TEST_mark2"; sleep 1
    step begin --es what plain --es recorder "$r" >/dev/null; step cam-on >/dev/null; settle 12
    f2=$(adb shell "find $FILES -name '*.mp4' -newer $FILES/TEST_mark2" 2>/dev/null | tr -d '\r' | head -1)
    ok "$r another take" "$([ -n "$f2" ] && filled "$f2" && [ "$(filming)" = yes ] && echo yes)" "after it the app films again: $(filming), $(size "$f2") bytes so far"
    step cam-off >/dev/null; settle 5
    ok "$r and it is saved at once" "$([ "$(filming)" = no ] && ! notice | grep -q "being saved" && echo yes)" "5 s after its Stop the notification says: $(notice)"
    step end | grep -E "back|NOT"
    films | while IFS= read -r i; do adb shell "rm -f '$i'" < /dev/null; done
    adb logcat -d > "$OUT/log_$r.txt"
}

adb shell mkdir -p "$FILES"
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p; done
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
through_intro; settle 5
adb logcat -G 16M
round old
round ours
adb shell rm -f "$FILES/TEST_mark" "$FILES/TEST_mark2"
say "INFO script done"
