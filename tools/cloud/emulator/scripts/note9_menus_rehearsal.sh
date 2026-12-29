# Rehearsal of the Note 9 menus look (W1-P115): the same project, the same steps and the same way of reading the screen
# (the app's own view dump, which does not wait for Joybot to stand still). Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
screen() { local i; rm -f /tmp/ui.xml
    for i in 1 2 3; do
        adb shell "am broadcast -n $PKG/com.fadcam.debug.ViewTreeDumpReceiver --es out w$RANDOM.xml --ez all true" >/tmp/bc.txt
        adb exec-out run-as $PKG sh -c 'cat files/viewtree/*.xml' > /tmp/ui.xml
        grep -q '</hierarchy>' /tmp/ui.xml && return 0; sleep 2
    done; res "MISS screen read: $(tail -1 /tmp/bc.txt)"; return 1; }
# at <needle>: centre of the first match that is on the screen
at() { screen && PYTHONPATH="$HERE_LIB" python3 - "$1" <<'PY'
import sys, uia
for n in uia.match(uia.nodes('/tmp/ui.xml'), sys.argv[1]):
    l, t, r, b = n["b"]
    if r > l and b > t and 0 <= n["cx"] < 1080 and 0 <= n["cy"] < 2220:
        print(n["cx"], n["cy"]); break
PY
}
press() { local xy; xy=$(at "$1"); [ -n "$xy" ] || { res "MISS $2: no '$1'"; shot "miss_$2"; cp /tmp/ui.xml "$OUT/miss_$2.xml"; return 1; }
    adb shell input tap $xy; settle "${3:-4}"; }
hold() { adb shell input swipe $1 $2 $1 $2 "$3"; }
tool() { local i xy from to
    for i in $(seq 1 26); do
        xy=$(at "$1"); if [ -n "$xy" ] && [ "${xy#* }" -gt 1800 ]; then adb shell input tap $xy; settle 10; return 0; fi
        if [ "$i" -le 9 ]; then from=920; to=320; else from=160; to=760; fi
        adb shell input swipe $from 2131 $to 2131 600; settle 2
    done
    res "MISS tool '$1'"; shot "miss_tool_$i"; cp /tmp/ui.xml "$OUT/miss_tool_${1#=}.xml"; return 1; }
look() { settle 3; shot "$1"; screen; cp /tmp/ui.xml "$OUT/ui_$1.xml"; res "SHOT $1"; }
back() { key 4; settle 2; }

through_intro; settle 3
launch_app; settle 8
A="$HERE_LIB/assets/knob_follow_more"; ID=TEST-looks-menus-emu; P=files/faditor/projects/$ID
adb shell screenrecord --time-limit 6 /sdcard/TEST_film.mp4
adb pull /sdcard/TEST_film.mp4 /tmp/TEST_film.mp4 >/dev/null
python3 - "$A/project.json" $ID /tmp/demo_menus.json <<'PY'
import json, sys
src, pid, out = sys.argv[1:4]
d = json.load(open(src, encoding="utf-8"))
d["id"] = pid; d["name"] = pid
t = d["timeline"]
first = t["clips"][0]
film = dict(first, id="TEST-film", sourceUri="project://TEST_film.mp4", imageClip=False, inPointMs=0, outPointMs=4000,
            sourceDurationMs=4000, captionsEnabled=True, fx={"cards": [], "nextSlot": 0})
def words(*w): return [{"t": x, "s": i * 700, "e": i * 700 + 650} for i, x in enumerate(w)]
film["transcripts"] = [{"id": "tv1", "label": "TEST first listen", "engine": "whisper", "words": words("this", "is", "a", "test")},
                       {"id": "tv2", "label": "TEST second listen", "engine": "whisper", "words": words("this", "was", "the", "test")}]
t["clips"] = [film, first]; t["textOverlays"] = []   # the title lay over the caption and took its taps
json.dump(d, open(out, "w", encoding="utf-8"))
PY
echo '{"schemaVersion":1,"points":[{"id":"a","name":"Start","timeMs":0,"color":1},{"id":"b","name":"Good take","timeMs":2000,"color":0}],"regions":[],"activeRegionId":null,"loopEnabled":false}' > /tmp/marks.json
adb push /tmp/marks.json /data/local/tmp/TEST_menus_marks.json >/dev/null
adb push /tmp/demo_menus.json /data/local/tmp/TEST_menus.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/TEST_menus_sheet.png >/dev/null
adb push /tmp/TEST_film.mp4 /data/local/tmp/TEST_film.mp4 >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/TEST_menus.json $P/project.json && run-as $PKG cp /data/local/tmp/TEST_menus_sheet.png $P/sheet.png && run-as $PKG cp /data/local/tmp/TEST_film.mp4 $P/TEST_film.mp4 && run-as $PKG cp /data/local/tmp/TEST_menus_marks.json $P/timeline-marks.json"
fresh() { local i; adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$ID" >/dev/null; settle 20
    for i in 1 2 3 4; do [ -n "$(at editor_timeline_view)" ] && break; settle 5; done
    local xy; xy=$(at "=Got it"); [ -n "$xy" ] && { adb shell input tap $xy; settle 2; }; }

fresh; look studio
press tool_add_asset add && { look add_media; back; }
tool "=Film shape" && { look canvas; back; }
XY=$(at btn_soft_snap); [ -n "$XY" ] && { hold $XY 900; settle 3; look snapping; back; }
tool "=Loop" && { look loop; back; }
tool "=Move" && { look move; back; }
press "Open the marks list" marks && { look marks_drawer; back; }
fresh
tool "=Adjust" && { look effects
    press "=Off" follow_music && { look follow_music; back; }
    press "An object" follow_object && { look follow_object; back; }; }
fresh
tool tool_sprites && { look sprite_palette; press "=More" track_menu 3 && { look track_menu; back; }; }
fresh
tool tool_transitions && press transition_cross_dissolve card 5 && {
    [ -n "$(at transition_inspector_type)" ] || tool tool_transitions
    look transition_bar; press transition_inspector_type types && { look transition_types; back; }; }
fresh
tool tool_transcript && {
    XY=$(at "TEST second listen"); if [ -n "$XY" ]; then hold $XY 900; settle 3; look version_menu; back; else res "MISS version chips"; fi
    XY=$(at "this was the test"); [ -n "$XY" ] || XY=$(at "this is a test"); [ -n "$XY" ] || XY=$(at "=this")
    if [ -n "$XY" ]; then hold $XY 900; settle 3; look word_drawer; back; else res "MISS transcript words"; cp /tmp/ui.xml "$OUT/miss_words.xml"; fi; }
fresh
tool tool_settings && { settle 3; look settings
    XY=$(at "=Tall column"); if [ -n "$XY" ]; then hold $XY 1500; look settings_held; settle 6; look settings_after_hold; else res "MISS Tall column"; fi; back; }
fresh
tool "=Captions" && { look captions_drawer; }
fresh
# two quick taps on the caption in the picture: its style bar and the caption keyframes drawer
adb shell "input tap 690 1085 & sleep 0.12; input tap 690 1085"; settle 12; look caption_drawer
[ -n "$(at caption_kf_prev)" ] || res "MISS caption keyframes drawer"
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
