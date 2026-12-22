# W1-P016 (one word bold in captions) and W1-P022 (the landing line on a clip's edge and on a reorder drop).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh" 2>/dev/null || . "$(dirname "${BASH_SOURCE[0]}")/kbd_studio_a_lib.sh"
seed
ROT=0
PROJ=files/faditor/projects/$PID_KBD
saved() { adb exec-out run-as "$PKG" cat "$PROJ/project.json" 2>/dev/null; }
word0() { saved | python3 -c 'import json,sys; c=json.load(sys.stdin)["timeline"]["clips"][0]; print([(w["t"], w.get("bold", False)) for w in c["transcripts"][c.get("activeTranscript",0)]["words"][:3]])'; }

fresh 0; shot cap_open
if tool tool_transcript; then
    settle 4; shot cap_transcript
    dump >/dev/null
    read -r X Y <<< "$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("resource-id", "").endswith("/transcript_view"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print(x0 + 90, y0 + 40); break
PY
)"
    echo "first word at ${X:-none} ${Y:-none}"
    echo "words before: $(word0)"
    hold "${X:-200}" "${Y:-1400}" 900; settle 5; if has "Got it"; then tap_text "Got it"; settle 2; fi; shot cap_word_editor
    if has word_sync_b; then
        tap_text word_sync_b; settle 6; shot cap_bold_on
        echo "words after B: $(word0)"
        word0 | grep -q "('this', True)" && echo "VERDICT PASS P016 B makes the word bold in captions" || echo "VERDICT FAIL P016 B did not bold the word"
        tap 1022 82; settle 4; shot cap_after
        tap_text btn_undo; settle 6; shot cap_undone
        echo "words after undo: $(word0)"
    else echo "VERDICT FAIL P016 no B in the word drawer"; fi
else echo "VERDICT FAIL P016 no transcript tool"; fi

# two clips on the spine, so one can be trimmed and one carried past the other
python3 - /tmp/kbd_project.json <<'PY'
import json, sys, copy
d = json.load(open(sys.argv[1])); a = d["timeline"]["clips"][0]
a.update(inPointMs=0, outPointMs=3000); a.pop("fx", None); a["captionsEnabled"] = False
b = copy.deepcopy(a); b.update(id="kbd-clip-2", inPointMs=10000, outPointMs=13000)
d["timeline"].update(clips=[a, b], audioClips=[], textOverlays=[])
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/kbd_project.json /data/local/tmp/kbd_project.json >/dev/null
clips() { saved | python3 -c 'import json,sys; print([(c["id"][-6:], c["inPointMs"], c["outPointMs"]) for c in json.load(sys.stdin)["timeline"]["clips"]])'; }
fresh 0; shot seam_open
adb shell input tap 700 1934; settle 5; shot seam_selected
echo "clips before: $(clips)"
# trim the first clip's end and look while the finger is still down
touch() { adb shell input motionevent "$1" "$2" "$3" >/dev/null 2>&1; }
touch DOWN 664 1942; for x in 650 620 590 560; do touch MOVE $x 1942; done; settle 3; shot seam_trimming; touch UP 560 1942; settle 8; shot seam_trimmed
echo "clips after trim: $(clips)"
# carry the second clip in front of the first
# a carry starts with an upward pull
touch DOWN 720 1942; settle 1; for y in 1920 1890 1860; do touch MOVE 720 $y; done; settle 1; for x in 620 480 360 260 200; do touch MOVE $x 1900; done; settle 3; shot seam_carrying; touch UP 200 1900; settle 8; shot seam_dropped
echo "clips after drop: $(clips)"
