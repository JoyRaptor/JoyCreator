# BOT2-j walk 1 of 2: every "Do it for me" (ask, do, one Undo), nothing to do it to, pressed twice, and the video player. See help_doit_lib.sh.
. "$HERE_LIB/scripts/help_doit_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/help_doit_lib.sh"

# ── each job: ask, do, undo ──────────────────────────────────────────────────────────────────────────────────────
job() {   # job <name> <project> <question> <python test on [clips, blends, visualizers, texts, tops] = s>
    use "$2"; local b a; question "$3"; b=$(state)
    settle 2; [ "$(state)" = "$b" ]; ok $? "$1: asking changed nothing"
    shot "job_$1_asked"
    press "Do it for me"; ok $? "$1: the answer has Do it for me" || return
    changed 45 "$b"; ok $? "$1: the button did something"
    a=$(state); shot "job_$1_done"
    python3 -c "import json,sys; s=json.loads(sys.argv[1]); sys.exit(0 if ($4) else 1)" "$a"; ok $? "$1: it did the whole job" "$a"
    press "Undo"; ok $? "$1: its card has Undo"
    back "$b"; ok $? "$1: one Undo took it all back" "$(state)"
    shot "job_$1_undone"
}
job captions three "how do I add subtitles" "all(c[3] for c in s[0])"
job ums three "how do I cut out the ums" "[len(c[4]) for c in s[0]] == [2,0,1]"
job transitions three "how do I add transitions between clips" "len(s[1]) == 2"
job silences long "how do I remove the silences" "len(s[0][0][4]) >= 2"
job visualizer song "how do I make a visualizer" "len(s[2]) == 1"

# the slide: Joybot asks his questions, then builds it
use three; question "how do I make a slide"; b=$(state)
press "Make one with me"; ok $? "slide: the answer offers to make one"; settle 3
press "Title"; settle 3; adb shell input keyevent 123; adb shell input text "Beach"; settle 1; vdump; adb shell input tap $(last chat_send); settle 3
vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/ui_slide_mood.txt"; shot slide_mood
[ "$(state)" = "$b" ]; ok $? "slide: his questions change nothing"
for c in Calm 1 2 3; do   # the mood, then the first choice of any question after it (the row beside his face)
    vdump; [ "$(at '=Never mind')" != 0 ] || break
    if [ "$c" = Calm ]; then xy=$(last "=Calm"); else
        xy=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | awk '/^Never mind \|/ {print p; exit} / \| .* True \(/ {if (!s) p=$0} / Never mind/ {s=1}' | grep -o '([0-9, ]*)$' | tr -d '(),' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'); fi
    [ -n "$xy" ] || break; adb shell input tap $xy; settle 4
done
shot slide_answered
changed 90 "$b"; ok $? "slide: it is made"; shot slide_done
press "Undo"; back "$b"; ok $? "slide: one Undo took it away" "$(state)"

# the picture: he asks what it should show; nothing happens until told
use three; question "how do I make a picture"; b=$(state); press "Make a picture"; ok $? "picture: the answer offers to make one"; settle 3
[ "$(says 'What should the picture show')" != 0 ]; ok $? "picture: he asks what it should show"
press "Never mind"; settle 2; [ "$(state)" = "$b" ]; ok $? "picture: Never mind leaves the project alone"

# transcribing: this emulator has no speech engine: said plainly, nothing changed, still alive
for q in "transcribe|how do I transcribe my video" "captions_new|how do I add subtitles"; do
    use raw; question "${q#*|}"; b=$(state); press "Do it for me"; ok $? "${q%%|*}: the answer has Do it for me"
    settle 45; shot "job_${q%%|*}_said"; vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | tail -30 > "$OUT/ui_${q%%|*}.txt"
    in_front "com.fadcam"; ok $? "${q%%|*}: no crash"
    if [ "$(state)" = "$b" ]; then res "PASS ${q%%|*}: could not run here, and nothing changed"; else press "Undo"; back "$b"; ok $? "${q%%|*}: one Undo took it all back"; fi
done

# ── nothing to do it to ─────────────────────────────────────────────────────────────────────────────────────────
for q in "how do I add subtitles" "how do I cut out the ums" "how do I add transitions between clips" "how do I remove the silences" "how do I make a visualizer" "how do I transcribe my video"; do
    for try in 1 2 3; do   # the emulator drops out now and then, and the dump is then the screen before: his question must be on it
        adb wait-for-device; use empty; question "$q"; b=$(state); rm -f /tmp/ui.xml; vdump
        [ "$(at "=$q")" != 0 ] && [ "${b#unreadable}" = "$b" ] && break; echo "asked again: $q"; settle 20
    done
    [ "$(at "=$q")" != 0 ]; ok $? "empty project: \"$q\" is on screen"; shot "empty_$(echo "$q" | tr ' ' _)"
    [ "$(at '=Do it for me')" = 0 ] && [ "$(state)" = "$b" ]; ok $? "empty project: \"$q\" offers nothing it can't do"
done

# ── pressed twice, and pressed again when it is done ────────────────────────────────────────────────────────────
twice() {   # twice <name> <project> <question>
    use "$2"; question "$3"; local b a xy; b=$(state); vdump; xy=$(last "=Do it for me")
    [ -n "$xy" ] || { res "FAIL twice $1: no Do it for me"; return; }
    adb shell "input tap $xy; input tap $xy"; changed 45 "$b"; settle 4; a=$(state); shot "twice_$1"
    vdump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Do it for me")
    if [ -n "$xy" ]; then adb shell input tap $xy; settle 10; [ "$(state)" = "$a" ]; ok $? "again $1: pressing it once more changes nothing more" "$(state)"; shot "again_$1"; else res "LOOK again $1: the button has scrolled away"; fi
    press "Undo"; back "$b"; ok $? "twice $1: one Undo still takes it all back" "$(state)"
}
twice transitions three "how do I add transitions between clips"
twice captions three "how do I add subtitles"
twice visualizer song "how do I make a visualizer"

# ── the video player ────────────────────────────────────────────────────────────────────────────────────────────
adb shell mkdir -p /sdcard/Movies; adb push /tmp/talk.mp4 /sdcard/Movies/DOIT.mp4 >/dev/null
player() {   # player <name> <question> <what must happen: a log line, or words on screen>
    adb shell input keyevent 4; adb shell input keyevent 3; adb shell am force-stop "$PKG"; settle 2; adb logcat -c
    adb shell su 0 am start -W -n "$PKG/com.fadcam.ui.player.PlayerActivity" -d "file:///sdcard/Movies/DOIT.mp4" --es item_display_name DOIT.mp4 >/dev/null 2>&1; settle 5
    ask "$2" PLAYER --ez over_studio true; topic >/dev/null; settle 4; shot "player_$1_asked"
    adb logcat -d -s PlayerEdits:I | grep -q "quick edit"; [ $? != 0 ]; ok $? "player $1: asking changed nothing"
    press "Do it for me"; ok $? "player $1: the answer has Do it for me ($(topic))" || return
    settle 6; shot "player_$1_done"; vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/ui_player_$1.txt"
    { adb logcat -d -s PlayerEdits:I PlayerChatTools:I; cat "$OUT/ui_player_$1.txt"; adb shell dumpsys activity activities | grep -E "ResumedActivity"; } | grep -q -i -E "$3"; ok $? "player $1: the button does it"
    [ "$(says "That didn.t work")" = 0 ]; ok $? "player $1: he doesn't say it didn't work"
}
player mute "how do I take out the sound" "quick edit mute"
player turn "how do I rotate the video" "Turn right|quick edit turn"
player look "how do I make it black and white" "How strong"
player voice "how do I get rid of background noise" "quick edit clean_voice"
player rename "how do I rename this file" "Rename|new name|Joy Creator folder"
player share "how do I send this video to someone" "Chooser|Resolver|Share"
finish
