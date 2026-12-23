# Shared by help_doit_all.sh and help_doit_awkward.sh (BOT2-j, 12-22): EVERY "Do it for me" walked on a phone with no AI: asking changes nothing, the button does the job, one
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
clips = {"three": [a, b, c], "two": [b, c], "one": [b], "long": [clip("doit-l", "Talk", 70000, words(130, 530, ()))],
         "raw": [clip("doit-r", "Raw", 10000, None)]}.get(kind, [])
audio = [{"id": "doit-s", "sourceUri": "project://tone.wav", "inPointMs": 0, "outPointMs": 15000, "sourceDurationMs": 20000,
          "offsetMs": 0, "volumeLevel": 1.0, "label": "Song"}] if kind == "song" else []
# "savedEmptyTimeline" is what the app writes when the person deletes everything; without it an empty file is taken for
# a damaged one and the backup is opened instead (ProjectStorage.loadFromDisk)
print(json.dumps({"savedEmptyTimeline": kind == "empty", "schemaVersion": 7, "id": "emu-kbd-0001", "name": "Do it check", "createdAt": 1795889329454,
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
ok() { if [ "$1" = 0 ]; then res "PASS $2"; else res "FAIL $2${3:+: $3}"; return 1; fi; }

# finish: the crash check and the count
finish() {
    adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
    echo "script done: $(grep -c ^PASS "$R") passed, $(grep -c ^FAIL "$R") failed"
}
