# BOT2-j (12-22): EVERY "Do it for me" walked on a phone with no AI: asking changes nothing, the button does the job, one
# Undo takes it all back. Then the awkward cases: nothing to do it to, pressed twice, pressed again when it is done, the
# project changed between the question and the press, pressed while exporting, and with the chat BESIDE an open Studio
# (sideways), still and while playing. Results: $OUT/result.txt. The same rules run without a phone in DoItE2E.
# This emulator has no speech engine and no FFmpeg (x86): transcribing and the player's renders can only be checked up to
# "said plainly, nothing changed, no crash" here; the phone queue proves the rest.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/kbd_studio_a_lib.sh"
. "$HERE_LIB/lib_joybot.sh"
P="files/faditor/projects/$PID_KBD"
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
through_intro; settle 2
# 70 s of tone with two quiet stretches (20-26 s, 40-47 s), so "remove the silences" has something to find
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=360x640:rate=15:duration=70 \
    -f lavfi -i "sine=f=440:d=70,volume='if(between(t,20,26)+between(t,40,47),0,1)':eval=frame" \
    -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest /tmp/talk.mp4
ffmpeg -loglevel error -y -f lavfi -i sine=frequency=330:duration=20 -ar 16000 -ac 1 /tmp/tone.wav
for f in talk.mp4 tone.wav; do adb push /tmp/$f /data/local/tmp/doit_$f >/dev/null; adb shell chmod 644 /data/local/tmp/doit_$f; done

# mk <kind>: three (3 clips with ums, no captions, no blends) | two (the same without its first clip) | long (one 70 s talk)
#            | song (a sound and no picture) | raw (one clip with no words yet) | empty
mk() {
    python3 - "$1" > /tmp/doit_project.json <<'PY'
import json, sys
kind = sys.argv[1]
def words(n, gap, ums):
    return [{"t": ("um" if i in ums else "word%d" % i), "s": 200 + i * gap, "e": 200 + i * gap + 350} for i in range(n)]
def clip(cid, name, out, w):
    c = {"id": cid, "sourceUri": "project://talk.mp4", "inPointMs": 0, "outPointMs": out, "sourceDurationMs": 70000,
         "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "cropPreset": "none",
         "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "displayName": name}
    if w: c.update({"transcripts": [{"id": cid + "-t", "label": "First", "engine": "vosk", "words": w}], "activeTranscript": 0,
                    "captionsEnabled": False, "captionStyleId": "pop"})
    return c
a, b, c = (clip("doit-a", "Alpha", 10000, words(20, 450, (4, 9))), clip("doit-b", "Beta", 10000, words(20, 450, ())),
           clip("doit-c", "Gamma", 10000, words(20, 450, (7,))))
clips = {"three": [a, b, c], "two": [b, c], "long": [clip("doit-l", "Talk", 70000, words(130, 530, ()))],
         "raw": [clip("doit-r", "Raw", 10000, None)]}.get(kind, [])
audio = [{"id": "doit-s", "sourceUri": "project://tone.wav", "inPointMs": 0, "outPointMs": 15000, "sourceDurationMs": 20000,
          "offsetMs": 0, "volumeLevel": 1.0, "label": "Song"}] if kind == "song" else []
print(json.dumps({"schemaVersion": 7, "id": "emu-kbd-0001", "name": "Do it check", "createdAt": 1795889329454,
    "lastModified": 1795889706543, "timeline": {"clips": clips, "rippleMode": "ripple", "audioClips": audio, "textOverlays": []},
    "canvasPreset": "original", "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}))
PY
    adb push /tmp/doit_project.json /data/local/tmp/doit_project.json >/dev/null
}
put() { adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/doit_project.json $P/project.json && run-as $PKG cp /data/local/tmp/doit_talk.mp4 $P/talk.mp4 && run-as $PKG cp /data/local/tmp/doit_tone.wav $P/tone.wav"; }
use() { adb shell am force-stop "$PKG"; settle 1; mk "$1"; put; }
# state: what a viewer would see change
state() {
    adb exec-out run-as "$PKG" cat "$P/project.json" > /tmp/p.json 2>/dev/null
    python3 - <<'PY'
import json
try: d = json.load(open("/tmp/p.json", encoding="utf-8"))["timeline"]
except Exception as e: print("unreadable", e); raise SystemExit
out = [[c.get("id"), c["inPointMs"], c["outPointMs"], bool(c.get("captionsEnabled")), c.get("removedSpans") or [],
        [sum(1 for w in t["words"] if w.get("x") or w.get("struck") or len(w) > 4) for t in c.get("transcripts", [])]] for c in d["clips"]]
print(json.dumps([out, [(t["type"], t["clipIndex"]) for t in d.get("transitions", [])],
    [w.get("audioSourceRef") for w in d.get("waveformOverlays", [])], len(d.get("textOverlays", [])), len(d.get("overlayClips", []))]))
PY
}
at() { python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "$1" | wc -l; }
last() { python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" $(( $(at "$1") - 1 )); }   # the newest button of that name
press() { vdump; local xy; xy=$(last "=$1"); [ -n "$xy" ] || return 1; adb shell input tap $xy; }
says() { vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -c "$1"; }
topic() { local i t; for i in $(seq 1 25); do t=$(adb logcat -d -s JoybotHelp:I 2>/dev/null | grep -a "topic " | tail -1 | sed 's/.*topic \([a-z_0-9]*\) .*/\1/' | tr -d '\r'); [ -n "$t" ] && { echo "$t"; return 0; }; sleep 1; done; return 1; }
question() { ask "$1" STUDIO --es chat_project "$PID_KBD"; topic >/dev/null || { settle 5; ask "$1" STUDIO --es chat_project "$PID_KBD"; topic >/dev/null; }; settle 4; }
# changed <seconds> <before>: waits for the project to differ
changed() { local i; for i in $(seq 1 "$1"); do [ "$(state)" != "$2" ] && { settle 3; return 0; }; sleep 1; done; return 1; }
back() { local i; for i in $(seq 1 12); do [ "$(state)" = "$1" ] && return 0; sleep 1; done; return 1; }
ok() { [ "$1" = 0 ] && res "PASS $2" || res "FAIL $2${3:+: $3}"; }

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
for i in 1 2 3 4; do   # the first choice of each question that is left: they sit in the row under his face
    vdump; xy=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -B8 "^Never mind |" | grep "True (" | head -1 | grep -o '([0-9, ]*)$' | tr -d '(),' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
    [ -n "$xy" ] && [ "$(at '=Never mind')" != 0 ] || break; adb shell input tap $xy; settle 4
done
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
    use empty; question "$q"; b=$(state); vdump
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
use three; adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity" -e project_id "$PID_KBD" --ez keep_awake false >/dev/null; settle 4
b=$(state); ask "how do I add subtitles" STUDIO --es chat_project "$PID_KBD" --ez over_studio true; topic >/dev/null; settle 4
adb shell dumpsys notification | grep -q "$PKG" && res "LOOK exporting: a notification is up while the button is pressed"
press "Do it for me"; changed 45 "$b"; ok $? "exporting: the job is done"; shot exporting_done
press "Undo"; back "$b"; ok $? "exporting: one Undo took it back"
for i in $(seq 1 150); do adb logcat -d | grep -q -E "ExportService.*Export (completed|failed|cancelled)" && break; sleep 2; done
adb logcat -d | grep -a -E "ExportService.*Export (completed|failed|cancelled)" | tail -2 | tee "$OUT/export_end.txt"

# ── the chat BESIDE an open Studio (sideways): the change lands live ────────────────────────────────────────────
beside() {   # beside <name> <question> <test> <play|still>
    use three; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1
    adb logcat -c; adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 12; vdump
    [ "$(at 'Got it')" != 0 ] && { press "Got it"; settle 2; vdump; }
    local b a c1 c2; b=$(state)
    adb shell input tap $(last btn_ai_assistant); settle 8; vdump
    adb shell input tap $(last chat_input); settle 2; adb shell input text "$(echo "$2" | sed 's/ /%s/g')"; settle 1; adb shell input keyevent 111; settle 2
    vdump; adb shell input tap $(last chat_send); topic >/dev/null; settle 3
    vdump; [ "$(at chat_input)" != 0 ] || { res "FAIL beside $1: the chat closed"; shot "beside_$1_lost"; return; }
    [ "$4" = play ] && { adb shell input tap $(last btn_play_pause); settle 3; }
    shot "beside_$1_asked"
    press "Do it for me"; ok $? "beside $1: the answer has Do it for me"
    changed 45 "$b"; a=$(state); python3 -c "import json,sys; s=json.loads(sys.argv[1]); sys.exit(0 if ($3) else 1)" "$a"; ok $? "beside $1: it did the whole job" "$a"
    shot "beside_$1_done"
    if [ "$4" = play ]; then   # either still playing (the clock moves) or cleanly paused (the button says Play)
        vdump; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml time_current | head -1 > /tmp/c1; settle 2; vdump; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml time_current | head -1 > /tmp/c2
        python3 "$HERE_LIB/uia.py" find /tmp/ui.xml btn_play_pause | tee "$OUT/beside_play_button.txt"
        if cmp -s /tmp/c1 /tmp/c2; then grep -q "| Play" "$OUT/beside_play_button.txt"; ok $? "beside $1: the film is cleanly paused after the change" "$(cat "$OUT/beside_play_button.txt")"; else res "PASS beside $1: the film plays on ($(cat /tmp/c1) -> $(cat /tmp/c2))"; fi
    fi
    press "Undo"; ok $? "beside $1: the card has Undo"
    back "$b"; ok $? "beside $1: one Undo took it all back" "$(state)"
    shot "beside_$1_undone"
}
beside captions "how do I add subtitles" "all(c[3] for c in s[0])" still
beside ums "how do I cut out the ums" "[len(c[4]) for c in s[0]] == [2,0,1]" still
beside transitions "how do I add transitions between clips" "len(s[1]) == 2" play
adb shell settings put system user_rotation 0

# ── the video player ────────────────────────────────────────────────────────────────────────────────────────────
adb shell mkdir -p /sdcard/Movies; adb push /tmp/talk.mp4 /sdcard/Movies/DOIT.mp4 >/dev/null
player() {   # player <name> <question> <what must happen: a log line, or words on screen>
    adb shell am force-stop "$PKG"; settle 1; adb logcat -c
    adb shell su 0 am start -W -n "$PKG/com.fadcam.ui.player.PlayerActivity" -d "file:///sdcard/Movies/DOIT.mp4" --es item_display_name DOIT.mp4 >/dev/null 2>&1; settle 5
    ask "$2" PLAYER --ez over_studio true; topic >/dev/null; settle 4; shot "player_$1_asked"
    adb logcat -d -s PlayerEdits:I | grep -q "quick edit"; [ $? != 0 ]; ok $? "player $1: asking changed nothing"
    press "Do it for me"; ok $? "player $1: the answer has Do it for me ($(topic))" || return
    settle 6; shot "player_$1_done"; vdump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/ui_player_$1.txt"
    { adb logcat -d -s PlayerEdits:I PlayerChatTools:I; cat "$OUT/ui_player_$1.txt"; adb shell dumpsys activity activities | grep -E "ResumedActivity"; } | grep -q -i -E "$3"; ok $? "player $1: the button does it"
}
player mute "how do I take out the sound" "quick edit mute"
player turn "how do I rotate the video" "Turn right|quick edit turn"
player look "how do I make it black and white" "How strong"
player voice "how do I get rid of background noise" "quick edit clean_voice"
player share "how do I send this video to someone" "Chooser|Resolver|Share"
player rename "how do I rename this file" "Rename|new name|Joy Creator folder"
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done: $(grep -c ^PASS "$R") passed, $(grep -c ^FAIL "$R") failed"
