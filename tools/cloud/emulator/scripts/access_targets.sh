# ACC-1d: a tap just outside a small drawing works it (bigger touch areas, look unchanged). Undo in Studio's play row and
# Detect's menu. The tap points are outside the views the screen dump names. Results: $OUT/result.txt.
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

fresh
node() { screen && PYTHONPATH="$HERE_LIB" python3 - "$1" "$2" <<'PY'
import sys, uia
for n in uia.nodes('/tmp/ui.xml'):
    if n["rid"].endswith("/" + sys.argv[1]):
        print("%d %d %d %d" % n["b"] if sys.argv[2] == "box" else n["text"]); break
PY
}
tool "=Delete"; settle 3
before=$(node undo_count text); read l t r b <<<"$(node btn_undo box)"
res "INFO undo count $before, button $l $t $r $b"
adb shell input tap $((l - 12)) $(((t + b) / 2)); settle 8
after=$(node undo_count text); shot after_tap_beside_undo
[ "$before" != "0" ] && [ -n "$before" ] && [ "$after" = "0" ] && res "PASS a tap 6 dp left of the Undo sign undoes" || res "FAIL undo count $before then $after"
adb shell am force-stop $PKG; settle 2
adb shell am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room detect >/dev/null; settle 15
read l t r b <<<"$(node button_lab_menu box)"
res "INFO Detect menu sign $l $t $r $b"
adb shell input tap $((l - 20)) $(((t + b) / 2)); settle 8
shot after_tap_beside_menu
[ -n "$(node detect_menu_close box)$(node lab_sidebar_close_btn box)" ] && res "PASS a tap 10 dp left of Detect's menu sign opens it" || res "FAIL the menu did not open"
adb logcat -d -s AndroidRuntime:E | grep -q "FATAL EXCEPTION" && res "FAIL a crash" || res "PASS no crash"
