# Pictures of the drawers only read in code so far: the caption drawer and the word timing drawer, on the demo project
# with two TEST transcript words and captions on (W1-P115). Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
PID=TEST-studio-pickers; P="files/faditor/projects/$PID"; A="$HERE_LIB/assets/studio_pickers"
editor() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG cp /data/local/tmp/pick.json $P/project.json"
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20
    for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
}
two() { shot "$1"; dump "$1"; sleep 1; shot "$1_b"; res "SHOT $1"; }
tap_or() { tap_text "$1" >/dev/null 2>&1 || { res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1; }; settle 4; }

# the bottom strip is swiped until the Transcript tool shows
strip_to() {
    local i
    for i in 1 2 3 4 5 6 7 8; do
        tap_text "$1" >/dev/null 2>&1 && { settle 4; return 0; }
        adb shell input swipe 950 2112 250 2112 600; settle 3
    done
    res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1
}
through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
adb shell am force-stop "$PKG"; settle 2
DEMO=$(adb shell "run-as $PKG ls -t files/faditor/projects" | tr -d '\r' | head -1)
adb shell "run-as $PKG cat files/faditor/projects/$DEMO/project.json" > /tmp/demo.json
python3 - <<'PY'
import json
d = json.load(open('/tmp/demo.json', encoding='utf-8'))
c = next(c for c in d['timeline']['clips'] if not c.get('imageClip'))
c.pop('transcriptRefs', None)
c['transcripts'] = [{"id": "tv1", "label": "TEST listen", "engine": "whisper",
                     "words": [{"t": t, "s": i * 700, "e": i * 700 + 650} for i, t in enumerate(['this', 'is', 'a', 'test'])]}]
c['captionsEnabled'] = True
d['timeline']['layers']['audioTracks'] = []; d['timeline']['audioClips'] = []
json.dump(d, open('/tmp/demo_t.json', 'w', encoding='utf-8'))
PY
adb push /tmp/demo_t.json /data/local/tmp/demo_t.json >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/demo_t.json files/faditor/projects/$DEMO/project.json"
open_demo() { adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$DEMO" >/dev/null; settle 22; }
open_demo; shot captions_on; dump captions_on
# double tap the caption for its drawer
adb shell "input tap 540 1090; input tap 540 1090"; settle 5; shot caption_drawer; dump caption_drawer; res "SHOT caption_drawer"
open_demo
strip_to "tool_transcript" transcript && {
    dump >/dev/null; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "this is a test")
    [ -n "$XY" ] || XY="780 390"
    adb shell input swipe $XY $XY 900; settle 5; shot word_held; dump word_held; res "SHOT word_held"; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
