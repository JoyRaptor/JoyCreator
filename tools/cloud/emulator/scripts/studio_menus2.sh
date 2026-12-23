# The stock pop-ups (follow an object, follow the music, the sprite track menu), the word and caption keyframe drawers
# and the transition bar (W1-P115). Projects: knob_follow_more (a clip and two sprites) and the demo project with four
# TEST words as captions. Used for BEFORE and AFTER. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
tap_or() { tap_text "$1" >/dev/null 2>&1 || { res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1; }; settle 4; }
strip_to() {
    local i
    for i in 1 2 3 4 5 6 7 8 9; do
        tap_text "$1" >/dev/null 2>&1 && { settle 4; return 0; }
        adb shell input swipe 950 2112 250 2112 600; settle 3
    done
    res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1
}
open_project() { adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$1" >/dev/null; settle 22
    for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# drawer_find <words> <name>: scroll the open drawer until the words show, then tap them and photograph what opens
drawer_find() {
    local i
    for i in 1 2 3 4 5; do
        if tap_text "$1" >/dev/null 2>&1; then settle 4; shot "$2"; dump "$2"; res "SHOT $2"; key 4; settle 2; return 0; fi
        adb shell input swipe 540 1800 540 1400 500; settle 3
    done
    res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"
}
through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
adb shell am force-stop "$PKG"; settle 2
DEMO=$(adb shell "run-as $PKG ls -t files/faditor/projects" | tr -d '\r' | head -1)

# ── the follow pop-ups and the sprite track menu ──
A="$HERE_LIB/assets/knob_follow_more"; P=files/faditor/projects/emu-knob-follow-more
adb push "$A/project.json" /data/local/tmp/kfm_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/kfm_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/kfm_project.json $P/project.json && run-as $PKG cp /data/local/tmp/kfm_sheet.png $P/sheet.png"
probe --es do watch
open_project emu-knob-follow-more
strip_to "Adjust" adjust && { settle 3; shot effects; drawer_find "An object" follow_object; drawer_find "follow the music" follow_music; }
open_project emu-knob-follow-more
probe --es do select --es id emu-star
strip_to "tool_sprites" sprites && { shot palette; dump palette; adb shell input tap 246 2178; settle 4; shot track_menu; dump track_menu
    grep -q "Ping-pong" /tmp/ui.xml && res "SHOT track_menu" || res "MISS track_menu"; key 4; }

# ── the transition bar ──
open_project "$DEMO"
strip_to "tool_transitions" transitions && tap_or "transition_cross_dissolve" card
dump >/dev/null; grep -q transition_inspector_type /tmp/ui.xml || strip_to "tool_transitions" transitions_again
shot transition_bar; dump transition_bar; res "SHOT transition_bar"

# ── the word drawer and the caption keyframe drawer ──
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG cat files/faditor/projects/$DEMO/project.json" > /tmp/demo.json
python3 - <<'PY'
import json
d = json.load(open('/tmp/demo.json', encoding='utf-8'))
c = next(c for c in d['timeline']['clips'] if not c.get('imageClip'))
c.pop('transcriptRefs', None)
c['transcripts'] = [{"id": "tv1", "label": "TEST listen", "engine": "whisper",
                     "words": [{"t": t, "s": i * 700, "e": i * 700 + 650} for i, t in enumerate(['this', 'is', 'a', 'test'])]}]
c['captionsEnabled'] = True
d['timeline']['transitions'] = []
d['timeline']['layers']['audioTracks'] = []; d['timeline']['audioClips'] = []
json.dump(d, open('/tmp/demo_t.json', 'w', encoding='utf-8'))
PY
adb push /tmp/demo_t.json /data/local/tmp/demo_t.json >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/demo_t.json files/faditor/projects/$DEMO/project.json"
open_project "$DEMO"
# one tap on the caption brings its style bar; the stopwatch there opens the keyframe drawer
adb shell input tap 540 1015; settle 4; tap_or "caption_kf_arm_shortcut" caption_bar; shot caption_drawer; dump caption_drawer
grep -q caption_kf_prev /tmp/ui.xml && res "SHOT caption_drawer" || res "MISS caption_drawer"
open_project "$DEMO"
strip_to "tool_transcript" transcript && {
    dump >/dev/null; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "this is a test"); [ -n "$XY" ] || XY="780 390"
    adb shell input swipe $XY $XY 900; settle 5; shot word_held; dump word_held; res "SHOT word_held"; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
