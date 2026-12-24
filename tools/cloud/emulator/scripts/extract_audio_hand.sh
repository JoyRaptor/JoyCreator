# STU-1s by hand (12-22): Extract audio, tapped in Studio, on a trimmed second clip; then on a sped-up one with a silence
# cut out of it. Each project is made by the debug door from two test films (6 s and 20 s, a tone in each), the second clip's
# trim / speed / cut written into the saved project, reopened, the second clip chosen on the timeline, Extract audio tapped.
# Checked from the saved project: the new sound starts where the clip starts, plays its trimmed part at its speed, carries
# its cut, the clip is muted; then one Undo takes the sound away and gives the clip its sound back.
# Break test: on a build before 85f794203 the sound sits at 0 with the whole 20 s at 1x (the checks below fail).
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PROJ="files/faditor/projects"
FAILS=0
say() { echo "$1"; echo "$1" >> "$OUT/result.txt"; case "$1" in FAIL*) FAILS=$((FAILS + 1));; esac; }
check() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
# tap_seen <needle>: tap the first match that is really on screen (a hidden view reports a zero box at 0,0: run
# 51045441606 tapped the Back arrow that way and left the editor); returns 1 when none is
tap_seen() {
    local xy
    dump
    xy=$(python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.match(uia.nodes(sys.argv[1]), sys.argv[3]):
    x0, y0, x1, y1 = n["b"]
    if x1 - x0 > 4 and y1 - y0 > 4 and y0 > 60:
        print(n["cx"], n["cy"]); break
PY
)
    [ -n "$xy" ] || return 1
    echo "tap '$1' at $xy"; tap $xy
}

command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
DIR="/sdcard/Android/data/$PKG/files"
for spec in "A 6 440" "B 20 660"; do
    set -- $spec
    ffmpeg -v error -f lavfi -i "testsrc2=s=480x270:r=30:d=$2" -f lavfi -i "sine=f=$3:d=$2" -c:v libx264 -preset ultrafast \
        -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart -y "/tmp/TEST_x$1.mp4" || { say "FAIL no test film $1"; exit 1; }
done

through_intro
settle 2
adb shell mkdir -p "$DIR"
adb push /tmp/TEST_xA.mp4 "$DIR/TEST_xA.mp4" | tail -1
adb push /tmp/TEST_xB.mp4 "$DIR/TEST_xB.mp4" | tail -1

# pid_of <name>: the id of the TEST project named "TEST <name>"
pid_of() {
    local d
    for d in $(adb shell run-as "$PKG" ls "$PROJ" | tr -d '\r'); do
        adb exec-out run-as "$PKG" cat "$PROJ/$d/project.json" 2>/dev/null | grep -q "\"TEST $1" && { echo "$d"; return; }
    done
}
pj() { adb exec-out run-as "$PKG" cat "$PROJ/$1/project.json" 2>/dev/null; }
open_id() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$DOOR" -e room studio -e project_id "$1" >/dev/null
    settle 15
    for l in "Got it" "Not now"; do tap_text "=$l" >/dev/null 2>&1; done
}

# one <name> <in> <out> <speed> <cut "a,b" or "">
one() {
    local name="$1" IN="$2" OUTP="$3" SP="$4" CUT="$5" id
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$DOOR" -e room studio-new -e name "$name" -e video "$DIR/TEST_xA.mp4,$DIR/TEST_xB.mp4" >/dev/null
    settle 25
    for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
    key KEYCODE_BACK; settle 4                       # leave: the project is saved
    adb shell am force-stop "$PKG"; settle 2
    id=$(pid_of "$name")
    [ -n "$id" ] || { say "FAIL $name: the door made no project"; return; }
    pj "$id" > "$OUT/${name}_0_made.json"
    python3 - "$OUT/${name}_0_made.json" "$OUT/${name}_1_set.json" "$IN" "$OUTP" "$SP" "$CUT" <<'PY' || { say "FAIL $name: project not as expected"; return; }
import json, sys
p = json.load(open(sys.argv[1]))
clips = p["timeline"]["clips"]
assert len(clips) == 2, "clips: %d" % len(clips)
b = clips[1]
b["inPointMs"], b["outPointMs"], b["speedMultiplier"] = int(sys.argv[3]), int(sys.argv[4]), float(sys.argv[5])
if sys.argv[6]:
    a, z = sys.argv[6].split(",")
    b["removedSpans"] = [[int(a), int(z)]]
p["timeline"]["audioClips"] = []
json.dump(p, open(sys.argv[2], "w"))
PY
    adb push "$OUT/${name}_1_set.json" "/data/local/tmp/TEST_x.json" >/dev/null
    adb shell "run-as $PKG cp /data/local/tmp/TEST_x.json $PROJ/$id/project.json"
    open_id "$id"
    shot "${name}_opened"
    # the second clip: seek into it from the overview strip (its top edge) at 80 %, then tap the film under the playhead
    dump "${name}_opened"
    TL=$(python3 -c '
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("editor_timeline_view"): print(*re.findall(r"\d+", n.get("bounds"))); break')
    [ -n "$TL" ] || { say "FAIL $name: no timeline on screen"; return; }
    read -r X0 Y0 X1 Y1 <<<"$TL"
    tap $(( X0 + (X1 - X0) * 80 / 100 )) $(( Y0 + (Y1 - Y0) * 4 / 100 )); settle 3
    tap $(( (X0 + X1) / 2 )) $(( Y0 + (Y1 - Y0) * 40 / 100 )); settle 3
    shot "${name}_second_chosen"
    tap_seen "Extract audio" || tap_seen "tool_audio" || { say "FAIL $name: no Extract audio button"; dump "${name}_no_button"; return; }
    settle 12
    shot "${name}_extracted"
    pj "$id" > "$OUT/${name}_2_extracted.json"       # saved by the editor 3 s after the edit
    python3 - "$OUT/${name}_2_extracted.json" "$IN" "$OUTP" "$SP" "$CUT" > "$OUT/${name}_judge.txt" <<'PY'
import json, sys
p = json.load(open(sys.argv[1]))
tl = p["timeline"]; c = tl["clips"]; a = tl.get("audioClips", [])
IN, OUTP, SP, CUT = int(sys.argv[2]), int(sys.argv[3]), float(sys.argv[4]), sys.argv[5]
start = round((c[0]["outPointMs"] - c[0]["inPointMs"]) / c[0].get("speedMultiplier", 1.0))
print("INFO clip A %d ms on the timeline; sounds %d" % (start, len(a)))
if len(a) != 1:
    print("FAIL one sound added (got %d)" % len(a)); sys.exit()
s = a[0]
print("INFO sound offset %s in %s out %s speed %s cuts %s" % (s.get("offsetMs"), s.get("inPointMs"), s.get("outPointMs"), s.get("speed", 1.0), s.get("removedSpans")))
def ok(t, c): print(("PASS " if c else "FAIL ") + t)
ok("the sound starts with the second clip (%d ms)" % start, abs(s.get("offsetMs", 0) - start) <= 2)
ok("it plays the clip's trimmed part %d-%d" % (IN, OUTP), s.get("inPointMs") == IN and s.get("outPointMs") == OUTP)
ok("at the clip's speed %.1fx" % SP, abs(float(s.get("speed", 1.0)) - SP) < 1e-3)
if CUT:
    x, z = [int(v) for v in CUT.split(",")]
    ok("it carries the clip's cut %d-%d" % (x, z), [[x, z]] == [list(v) for v in s.get("removedSpans", [])])
ok("the second clip is muted", c[1].get("audioMuted") is True)
PY
    sed "s/^/$name: /" "$OUT/${name}_judge.txt" | while read -r l; do say "$(echo "$l" | sed -E 's/^([^:]*): (PASS|FAIL|INFO) /\2 \1: /')"; done
    # the first sound in a project asks once when to analyse waveforms: answered, then one Undo in the same visit
    { tap_seen "=When opened" || tap_seen "=Lazily"; } >/dev/null && settle 2
    shot "${name}_before_undo"
    tap_seen "btn_undo" || say "FAIL $name: no Undo button"
    settle 6
    shot "${name}_undone"
    pj "$id" > "$OUT/${name}_3_undone.json"
    key KEYCODE_BACK; settle 3
    python3 - "$OUT/${name}_3_undone.json" <<'PY' > "$OUT/${name}_undo.txt"
import json, sys
tl = json.load(open(sys.argv[1]))["timeline"]
print("PASS" if len(tl.get("audioClips", [])) == 0 and tl["clips"][1].get("audioMuted") is False else "FAIL", "sounds %d, clip muted %s" % (len(tl.get("audioClips", [])), tl["clips"][1].get("audioMuted")))
PY
    read -r v rest < "$OUT/${name}_undo.txt"
    say "$v $name: one Undo takes the sound away and unmutes the clip ($rest)"
}

one extract_trim 4000 12000 1.0 ""
one extract_speed 4000 16000 2.0 "8000,10000"

for n in extract_trim extract_speed; do adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST $n'" >/dev/null; settle 3; done
adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && say "FAIL a crash: see logcat.txt"
say "$([ "$FAILS" = 0 ] && echo "ALL PASS" || echo "$FAILS FAILED")"
exit "$([ "$FAILS" = 0 ] && echo 0 || echo 1)"
