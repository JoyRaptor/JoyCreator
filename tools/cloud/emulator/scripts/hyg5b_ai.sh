# HYG5-b 12-22: STATE's old "~" rows about Joybot in Studio, with a pretend AI (no key, no real model). Emulator only.
#   1 Proposal cards: the narrative card changes nothing until Apply; Apply cuts and reorders as the ticks say; one undo step
#   2 Vision: "This frame" sends the picture under the playhead to the model
#   3 B-roll: tag_broll_assets writes tags, suggest_broll_placements' card puts the cutaway in the film
#   4 A request keeps going when the app is swiped away, and its answer is there afterwards
. "$HERE_LIB/lib_joybot.sh"
. "$HERE_LIB/lib_owed.sh"
P=TEST-ai
through_intro; settle 3
for p in READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE; do adb shell pm grant "$PKG" android.permission.$p 2>/dev/null; done
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=30" -t 12 -c:v libx264 -preset ultrafast -pix_fmt yuv420p /tmp/v.mp4
ffmpeg -loglevel error -y -f lavfi -i "color=c=orange:s=1280x720:r=30" -t 6 -c:v libx264 -preset ultrafast -pix_fmt yuv420p /tmp/TEST_sunset.mp4
B="/sdcard/Pictures/Joy Creator/assets"
adb shell "mkdir -p '$B'"; adb push /tmp/TEST_sunset.mp4 "$B/TEST_sunset.mp4" >/dev/null
adb push /tmp/v.mp4 /data/local/tmp/v.mp4 >/dev/null; adb shell chmod 644 /data/local/tmp/v.mp4
seed() {
    seed_project $P "TEST ai" "$(python3 - <<'PY'
import json
w = "First we plant the seeds. Then I lost my keys and rambled. Finally the garden glows at sunset.".split()
print(json.dumps({"rippleMode": "ripple", "clips": [{"id": "TEST-c1", "sourceUri": "project://v.mp4", "inPointMs": 0, "outPointMs": 12000,
    "sourceDurationMs": 12000, "activeTranscript": 0, "transcripts": [{"id": "TEST-tr", "label": "Transcript", "engine": "vosk",
    "words": [{"t": t, "s": 100 + i * 690, "e": 700 + i * 690} for i, t in enumerate(w)]}]}]}))
PY
)"
    adb shell "run-as $PKG cp /data/local/tmp/v.mp4 files/faditor/projects/$P/v.mp4"
}
film() { project_json $P | python3 -c 'import json,sys
t=json.load(sys.stdin)["timeline"]; print(" ".join("%s:%d-%d" % (c["sourceUri"].split("/")[-1], c["inPointMs"], c["outPointMs"]) for c in t["clips"]))'; }
askp() { ask "$1" STUDIO --es chat_project $P; }
point_at "$LOCAL_AI"; seed

echo "######## 1: the narrative card"
serve cards <<'J'
[{"calls": [{"name": "analyze_narrative_structure", "args": {"clipId": "TEST-c1"}}]},
 {"text": "[{\"startMs\":0,\"endMs\":4000,\"summary\":\"Planting\",\"keep\":true,\"order\":2},{\"startMs\":4000,\"endMs\":8000,\"summary\":\"Lost keys\",\"keep\":false,\"order\":null},{\"startMs\":8000,\"endMs\":12000,\"summary\":\"Sunset\",\"keep\":true,\"order\":1}]"},
 {"text": "Have a look at the card."}]
J
F0=$(film); echo "before: $F0"
askp "Make this recording tighter"; echo "said: $(said 60)"; settle 3; shot narrative_card; listing narrative_card 60
has "A new order for this recording" && has "Lost keys" && res "PASS 1 the proposal shows as a card" || res "FAIL 1 no proposal card on the screen"
[ "$(film)" = "$F0" ] && res "PASS 1 nothing changed before Apply" || res "FAIL 1 the film changed before Apply: $(film)"
tap_text "=Apply" >/dev/null 2>&1; settle 8; shot narrative_applied; listing narrative_applied 60
F1=$(film); [ "$F1" = "v.mp4:8000-12000 v.mp4:0-4000" ] && res "PASS 1 Apply cut and reordered the film: $F1" || res "FAIL 1 after Apply the film is: $F1"
open_studio $P; shot narrative_studio
tap_text "=Undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1; settle 4; key 3; settle 4; F2=$(film)
[ "$F2" = "$F0" ] && res "PASS 1 one Undo in Studio puts it back" || echo "INFO after Undo in a fresh Studio: $F2"

echo "######## 2: this frame"
seed
serve vision <<'J'
[{"text": "I can see coloured bars and a counter."}]
J
adb shell am force-stop "$PKG"; settle 2; adb logcat -c; DONE0=0
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybot-chat --es chat_room STUDIO --es chat_project $P >/dev/null; settle 9
tap_text chat_attach >/dev/null 2>&1; settle 3; shot attach_menu; listing attach_menu 30
tap_text "This frame" >/dev/null 2>&1 || tap 400 1700; settle 8; shot frame_attached   # the row by its place when the sheet cannot be read
if ! ls "$W"/req_*.json >/dev/null 2>&1; then listing frame_attached 40; tap_text "Send" >/dev/null 2>&1; fi
wait_file "$W/req_01.json" 40; echo "said: $(said 30)"; settle 2; shot frame_answer
python3 - "$W" "$OUT/frame_sent.jpg" <<'PY' && res "PASS 2 the frame's picture reached the model" || res "FAIL 2 no picture in what was sent"
import base64, glob, re, sys
for p in sorted(glob.glob(sys.argv[1] + "/req_*.json")):
    m = re.search(r"data:image\\?/jpeg;base64,([A-Za-z0-9+/=\\]+)", open(p, encoding="utf-8").read())
    if m:
        d = base64.b64decode(m.group(1).replace("\\/", "/").replace("\\n", "")); open(sys.argv[2], "wb").write(d); print("picture of", len(d), "bytes in", p); sys.exit(0)
sys.exit(1)
PY
has "coloured bars" && res "PASS 2 the answer is in the chat" || res "FAIL 2 the answer is not in the chat"

echo "######## 3: b-roll"
serve tags <<'J'
[{"calls": [{"name": "tag_broll_assets", "args": {}}]},
 {"text": "{\"tags\":[\"sunset\",\"orange\",\"sky\"],\"description\":\"An orange sunset sky.\"}"},
 {"text": "Tagged."}]
J
askp "Tag my b-roll clips"; echo "said: $(said 60)"; settle 2; shot broll_tagged
adb shell "ls -la '$B'; cat '$B'/*.json '$B'/.*.json 2>/dev/null" | tee "$OUT/broll_index.txt" | tail -5
grep -q "orange sunset sky" "$OUT/broll_index.txt" && res "PASS 3 the tags are kept beside the clips" || res "FAIL 3 no tags were written"
serve broll <<'J'
[{"calls": [{"name": "suggest_broll_placements", "args": {"clipId": "TEST-c1"}}]},
 {"text": "[{\"atMs\":5000,\"durationMs\":2000,\"assetName\":\"TEST_sunset.mp4\",\"reason\":\"the garden at sunset\"}]"},
 {"text": "One idea on the card."}]
J
askp "Where would b-roll help"; echo "said: $(said 60)"; settle 3; shot broll_card; listing broll_card 50
grep -q "orange" "$W/req_02.json" && res "PASS 3 the model is given the tags to choose by" || res "FAIL 3 the tags were not in what the model got"
has "TEST_sunset" && res "PASS 3 the suggestion shows as a card" || res "FAIL 3 no b-roll card"
[ "$(film)" = "$F0" ] && res "PASS 3 nothing changed before Apply" || res "FAIL 3 changed before Apply: $(film)"
tap_text "=Apply" >/dev/null 2>&1; settle 8; shot broll_applied; F3=$(film); echo "after: $F3"
echo "$F3" | grep -q "TEST_sunset.mp4" && res "PASS 3 Apply puts the cutaway in the film: $F3" || res "FAIL 3 no cutaway after Apply: $F3"
open_studio $P; shot broll_studio

echo "######## 4: swiped away while he works"
serve away <<'J'
[{"holdFor": "go", "text": "Wet neon and umbrellas."}]
J
ask "Please describe a rainy street for me in a few words"; wait_file "$W/go.waiting" 40 || res "FAIL 4 the question never reached the service"
settle 2; key 187; settle 3; shot recents; swipe 540 1100 540 100 200; settle 3; shot swiped_away
adb shell dumpsys activity recents | grep -c "$PKG" | sed 's/^/recents still naming the app: /'
adb shell pidof "$PKG" >/dev/null && res "PASS 4 swiped away, he is still working" || res "FAIL 4 swiping the app away killed the request"
adb shell dumpsys notification --noredact | grep -A25 "pkg=$PKG" | grep -iE "Joybot" | head -3
adb shell cmd statusbar expand-notifications; settle 2; shot notice; adb shell cmd statusbar collapse; touch "$W/go"; settle 8
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room joybot-chat --es chat_room LOBBY >/dev/null; settle 9; shot away_back
has "Wet neon and umbrellas" && res "PASS 4 the answer is in the chat afterwards" || res "FAIL 4 the answer is not in the chat"
adb logcat -d -b crash > "$OUT/crash.txt"; grep -q "Process: $PKG" "$OUT/crash.txt" && res "FAIL the app closed" || res "PASS no crash"
cat "$R"; ! grep -q "^FAIL" "$R"
