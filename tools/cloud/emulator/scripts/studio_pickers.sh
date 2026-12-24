# Pictures of the Studio's picture-list pickers and the transcript version menu, from a seeded TEST project. Used for
# BEFORE and AFTER (W1-P115). Two shots a second apart show a preview that moves. Results: $OUT/result.txt.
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
adb push "$A/project.json" /data/local/tmp/pick.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/pick_sheet.png >/dev/null
adb shell am force-stop "$PKG"
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/pick_sheet.png $P/sheet.png"

# transition type, then its direction, then the effects
editor; shot editor; dump editor
# the Transitions tool's Crossfade card lays a transition on the cut and opens its bar
strip_to "tool_transitions" transitions && tap_or "transition_cross_dissolve" card
# the panel closes as the cut is shown; opened again, the laid transition's bar is at its foot
dump >/dev/null; grep -q transition_inspector_type /tmp/ui.xml || strip_to "tool_transitions" transitions_again
shot inspector; dump inspector
if tap_or "transition_inspector_type" type; then
    two transition_types
    if tap_or "Wipe" direction; then two transition_direction; key 4; settle 3; fi
    tap_or "transition_inspector_type" type_again && { adb shell input swipe 540 1500 540 500 300; settle 2; tap_or "More effects" gl && { sleep 25; two transition_effects; }; }
fi
# sprite sheets and characters, from Add media
editor; tap_or "tool_add" add && { tap_or "Sprite" sprite && { tap_or "Load sprite sheet" load_sheet && { sleep 2; two sprite_sheets; }; }; }
editor; tap_or "tool_add" add2 && { tap_or "Character (Avatar" character && two characters; }
# the transcript version menu: hold a version's chip
# the version menu needs a clip with sound: two TEST versions go on the demo project's first video clip
adb shell am force-stop "$PKG"; settle 2
DEMO=$(adb shell "run-as $PKG ls -t files/faditor/projects" | tr -d '\r' | grep -v TEST | head -1)
adb shell "run-as $PKG cat files/faditor/projects/$DEMO/project.json" > /tmp/demo.json
python3 - <<'PY'
import json
d = json.load(open('/tmp/demo.json', encoding='utf-8'))
c = next(c for c in d['timeline']['clips'] if not c.get('imageClip'))
def words(*w): return [{"t": t, "s": i * 400, "e": i * 400 + 350} for i, t in enumerate(w)]
c.pop('transcriptRefs', None)
# (no music under the clip: with a sound under the playhead the panel shows no version chips)
d['timeline']['layers']['audioTracks'] = []; d['timeline']['audioClips'] = []
c['transcripts'] = [{"id": "tv1", "label": "TEST first listen", "engine": "whisper", "words": words('this', 'is', 'a', 'test')},
                    {"id": "tv2", "label": "TEST second listen", "engine": "whisper", "words": words('this', 'was', 'the', 'test')}]
json.dump(d, open('/tmp/demo_t.json', 'w', encoding='utf-8'))
PY
adb push /tmp/demo_t.json /data/local/tmp/demo_t.json >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/demo_t.json files/faditor/projects/$DEMO/project.json"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$DEMO" >/dev/null; settle 22
strip_to "tool_transcript" transcript && {
    dump >/dev/null; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "TEST second listen")
    if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; two version_menu
        tap_or "edit" rename && { settle 8; shot version_rename; res "SHOT version_rename"
            adb shell dumpsys input_method | grep -q "mInputShown=true" && res "PASS renaming brings up the keyboard" || res "FAIL renaming: no keyboard"; }
    else res "MISS version_menu"; shot miss_version; dump miss_version; fi; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
