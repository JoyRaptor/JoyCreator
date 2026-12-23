# BOT2-j walk 2 of 2: the chat beside an open Studio (still and playing), the project changed before the press, pressed
# while exporting, and the video player. See help_doit_lib.sh.
. "$HERE_LIB/scripts/help_doit_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/help_doit_lib.sh"

# ── the chat BESIDE an open Studio (sideways): the change lands live ────────────────────────────────────────────
beside() {   # beside <name> <question> <test> <play|still>
    use three; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1
    adb logcat -c; adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 12
    in_front FaditorEditorActivity || { adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 12; }
    vdump
    [ "$(at 'Got it')" != 0 ] && { press "Got it"; settle 2; vdump; }
    local b a c1 c2; b=$(state)
    adb shell input tap $(last btn_ai_assistant); settle 8; vdump
    adb shell input tap $(last chat_input); settle 2; local w sp=""; for w in $2; do adb shell input text "$sp$w"; sp=%s; sleep 2; done   # word by word: a long line loses letters here
    for i in $(seq 1 20); do vdump; [ "$(at "=$2")" != 0 ] && break; sleep 2; done   # beside a Studio the letters come slowly
    [ "$(at "=$2")" != 0 ]; ok $? "beside $1: the question is typed in full" "$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml chat_input)" || { shot "beside_$1_typed"; return; }; adb shell input keyevent 111; settle 2
    vdump; adb shell input tap $(last chat_send); topic >/dev/null; settle 3
    vdump; [ "$(at chat_input)" != 0 ] || { res "FAIL beside $1: the chat closed"; shot "beside_$1_lost"; return; }
    [ "$4" = play ] && { adb shell input tap $(last btn_play_pause); settle 3; }
    shot "beside_$1_asked"
    press "Do it for me"; ok $? "beside $1: the answer has Do it for me" || return
    changed 45 "$b"; a=$(state); python3 -c "import json,sys; s=json.loads(sys.argv[1]); sys.exit(0 if ($3) else 1)" "$a"; ok $? "beside $1: it did the whole job" "$a"
    shot "beside_$1_done"
    if [ "$4" = play ]; then   # either still playing (the clock moves) or cleanly paused (the button says Play)
        vdump; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml time_current | head -1 > /tmp/c1; settle 2; vdump; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml time_current | head -1 > /tmp/c2
        python3 "$HERE_LIB/uia.py" find /tmp/ui.xml btn_play_pause | tee "$OUT/beside_play_button.txt"
        if cmp -s /tmp/c1 /tmp/c2; then grep -q "| Play" "$OUT/beside_play_button.txt"; ok $? "beside $1: the film is cleanly paused after the change" "$(cat "$OUT/beside_play_button.txt")"; else res "PASS beside $1: the film plays on ($(cat /tmp/c1) -> $(cat /tmp/c2))"; fi
    fi
    press "Undo"; ok $? "beside $1: the card has Undo"
    back "$b"; ok $? "beside $1: one Undo took it all back" "$(state)"
    [ "$(says '^Undone')" != 0 ]; ok $? "beside $1: it was the card's Undo (he says Undone)"
    shot "beside_$1_undone"
}
beside captions "how do I add subtitles" "all(c[3] for c in s[0])" still
beside ums "how do I cut out the ums" "[len(c[4]) for c in s[0]] == [2,0,1]" still
beside transitions "how do I add transitions between clips" "len(s[1]) == 2" play
adb shell settings put system user_rotation 0

# ── the project changed between the question and the press (its first clip is gone) ─────────────────────────────
late() {   # late <name> <question> <test>
    use three; question "$2"; mk two; put; local b a; b=$(state); press "Do it for me"; ok $? "late $1: the button is there"
    changed 30 "$b"; a=$(state); shot "late_$1"
    python3 -c "import json,sys; s=json.loads(sys.argv[1]); sys.exit(0 if ($3) else 1)" "$a"; ok $? "late $1: it works on the project as it is now" "$a"
    press "Undo"; back "$b"; ok $? "late $1: one Undo goes back to the project as it was at the press" "$(state)"
}
late ums "how do I cut out the ums" "[len(c[4]) for c in s[0]] == [0,1]"
late captions "how do I add subtitles" "all(c[3] for c in s[0])"
use three; question "how do I add transitions between clips"; mk two; put; b=$(state); press "Do it for me"; settle 10; shot late_transitions
python3 -c "import json,sys; s=json.loads(sys.argv[1]); sys.exit(0 if all(t[1] < len(s[0])-1 for t in s[1]) else 1)" "$(state)"; ok $? "late transitions: no blend after the last clip" "$(state)"
use three; question "how do I cut out the ums"; mk empty; put; b=$(state); press "Do it for me"; settle 10; shot late_gone
[ "$(state)" = "$b" ] && in_front com.fadcam; ok $? "late: everything deleted, nothing broke"
[ "$(says 'lip not found')" = 0 ]; ok $? "late: said in plain words, no clip codes"

# ── while exporting: the export has its own copy; the job is done, undone, and the export ends well ─────────────
use two; adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity" -e project_id "$PID_KBD" --ez keep_awake false >/dev/null; settle 4
b=$(state); ask "how do I add subtitles" STUDIO --es chat_project "$PID_KBD" --ez over_studio true; topic >/dev/null; settle 4
adb shell dumpsys notification | grep -q "$PKG" && res "LOOK exporting: a notification is up while the button is pressed"
press "Do it for me"; changed 45 "$b"; ok $? "exporting: the job is done"; shot exporting_done
press "Undo"; back "$b"; ok $? "exporting: one Undo took it back"
for i in $(seq 1 60); do adb logcat -d | grep -a -q -E "ExportService.*Export (completed|failed|cancelled)" && break; sleep 2; done
adb logcat -d | grep -a -E "ExportService" | tail -12 > "$OUT/export_end.txt"; cat "$OUT/export_end.txt"
if grep -q "Export completed" "$OUT/export_end.txt"; then res "PASS exporting: the export finished"
elif grep -q "Export failed" "$OUT/export_end.txt"; then res "FAIL exporting: the export failed"
elif adb shell dumpsys activity services "$PKG" | grep -q "ExportService"; then res "PASS exporting: the export is still running after it all"
else res "LOOK exporting: the export's end was not seen"; fi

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
