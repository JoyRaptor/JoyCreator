# BOT-2 (12-22): a new person's questions asked on a phone with no AI: the right answer in the right room; where Joybot can
# do it himself the answer has "Do it for me", the change is really made, and Undo on its card takes it back whole.
# A question never changes anything by itself. Results: $OUT/result.txt.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/kbd_studio_a_lib.sh"
. "$HERE_LIB/lib_joybot.sh"
P="files/faditor/projects/$PID_KBD"
seed
# the same project with two ums in the talk and no captions yet
python3 - /tmp/kbd_project.json <<'PY'
import json, sys
d = json.load(open(sys.argv[1])); c = d["timeline"]["clips"][0]
for t in c["transcripts"]:
    t["words"][4]["t"] = "um"; t["words"][15]["t"] = "uh"
c["captionsEnabled"] = False; d["timeline"]["audioClips"] = []
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/kbd_project.json /data/local/tmp/kbd_project.json >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/kbd_project.json $P/project.json && run-as $PKG cp /data/local/tmp/kbd_clip.mp4 $P/clip.mp4"
# state: what a viewer would see change: captions on, words struck, cuts, clip lengths
state() {
    adb exec-out run-as "$PKG" cat "$P/project.json" > /tmp/p.json 2>/dev/null
    python3 - <<'PY'
import json
try: d = json.load(open("/tmp/p.json", encoding="utf-8"))
except Exception as e: print("unreadable", e); raise SystemExit
out = []
for c in d["timeline"]["clips"]:
    out.append((c.get("id"), c["inPointMs"], c["outPointMs"], bool(c.get("captionsEnabled")),
        sorted(k for k in c if "cut" in k.lower() or "skip" in k.lower() or "silence" in k.lower()),
        [tuple(sorted((k, str(v)) for k, v in w.items())) for t in c.get("transcripts", []) for w in t["words"] if len(w) > 3]))
print(json.dumps(out))
PY
}
topic() { local i t; for i in $(seq 1 25); do t=$(adb logcat -d -s JoybotHelp:I 2>/dev/null | grep -a "topic " | tail -1 | sed 's/.*topic \([a-z_0-9]*\) .*/\1/' | tr -d '\r'); [ -n "$t" ] && { echo "$t"; return 0; }; sleep 1; done; return 1; }
q() {   # q <room> <topic> <question>: which answer he gave
    adb shell am force-stop "$PKG"; settle 1
    ask "$3" "$1"; local t; t=$(topic)
    [ -n "$t" ] || { settle 5; ask "$3" "$1"; t=$(topic); }   # the emulator itself can restart between two questions
    [ "$t" = "$2" ] && res "PASS $1: $3 -> $t" || res "FAIL $1: $3 -> ${t:-no answer}, want $2"
    settle 2; shot "q_$2"
}
q LOBBY lost_drawing "where did my drawing go"
q LOBBY phone_full "my phone is full, how do I free up space"
q LOBBY crash_report "the app keeps closing, what do I do"
q JOYBRUSH joybrush_colour "how do I change the colour"
q JOYBRUSH joybrush_undo "how do I undo a mistake"
q AVATAR avatar_ready_made "how do I use one of the ready made characters"
q VISLAB vislab_export "how do I export"
q STUDIO studio_pick_several "how do I move several things together"
q STUDIO voice_wind "how do I get rid of wind noise"

doit() {   # doit <topic> <question>
    adb shell am force-stop "$PKG"; settle 1
    local b a u; b=$(state)
    ask "$2" STUDIO --es chat_project "$PID_KBD"; local t; t=$(topic); settle 4
    [ "$t" = "$1" ] && res "PASS STUDIO: $2 -> $t" || res "FAIL STUDIO: $2 -> ${t:-no answer}, want $1"
    [ "$(state)" = "$b" ] && res "PASS $1: asking changed nothing" || res "FAIL $1: asking changed the project"
    vdump; shot "do_$1_answer"
    read -r X Y <<< "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Do it for me")"
    [ -n "$X" ] || { res "FAIL $1: no Do it for me"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/ui_$1.txt"; return; }
    adb shell input tap "$X" "$Y"; settle 12; vdump; shot "do_$1_done"; a=$(state)
    [ "$a" != "$b" ] && res "PASS $1: Do it for me did it" || res "FAIL $1: Do it for me changed nothing"
    read -r X Y <<< "$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "=Undo" >/dev/null; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Undo")"
    [ -n "$X" ] || { res "FAIL $1: no Undo on the card"; return; }
    adb shell input tap "$X" "$Y"; settle 6; shot "do_$1_undone"; u=$(state)
    [ "$u" = "$b" ] && res "PASS $1: Undo took it back whole" || res "FAIL $1: after Undo: $u, before: $b"
}
doit captions "how do I add subtitles"
doit ums "how do I cut out the ums"
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
echo "script done"
