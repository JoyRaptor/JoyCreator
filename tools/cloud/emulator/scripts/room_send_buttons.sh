# FX1-c (owner's picks 12-10): VisLab's and TextLab's Send to Studio buttons, end to end. VisLab: tap Send to Studio in the
# top bar, Joybot asks "Which project should I take it to?", answer New project; Studio must open with a new project that
# holds the look as a visualiser moving with the song VisLab was playing (copied in). Then the look's own "Use in Studio"
# (the drawer's This look footer) must be there. TextLab: Send to Studio, New project; Studio opens with a title wearing
# the look. uiautomator cannot dump while the show animates, so the dialog's first row is also chosen by keys.
# Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$1" | tee -a "$OUT/result.txt"; }
top_activity() { adb shell "dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'" | tr -d '\r'; }
newest_project() { adb shell "run-as $PKG ls -t files/faditor/projects" 2>/dev/null | tr -d '\r' | head -1; }
tap_retry() {   # tap_retry <needle> <tries>: uiautomator fails while something animates; try a few times
    local i
    for i in $(seq 1 "${2:-6}"); do tap_text "$1" >/dev/null 2>&1 && return 0; settle 2; done
    return 1
}
answer_new_project() {   # the question's first row is "New project"
    settle 4
    shot "$1_question"
    if ! tap_retry "New project" 5; then
        echo "dump failed on the question: choosing its first row by keys"
        key 20; settle 1; key 66
    fi
}
studio_opened() {   # studio_opened <tag>: Studio on top within ~40 s
    local i t
    for i in $(seq 1 20); do
        t=$(top_activity)
        case "$t" in *FaditorEditorActivity*) return 0 ;; esac
        settle 2
    done
    echo "top: $t"; return 1
}

through_intro
adb shell am force-stop "$PKG"; settle 2
# The hand-off show is full-screen GL; on the GPU-less emulator it starved the device until it died (12-10 run). This
# script checks the flow, so the show is off here (his setting "handoff/show"); the show itself is judged on a phone.
printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="show" value="false" /></map>' > /tmp/handoff.xml
adb push /tmp/handoff.xml /data/local/tmp/handoff.xml >/dev/null
adb shell "run-as $PKG mkdir -p shared_prefs; run-as $PKG cp /data/local/tmp/handoff.xml shared_prefs/handoff.xml"
adb shell "run-as $PKG cat shared_prefs/handoff.xml"; echo
before=$(newest_project)

# ---- VisLab ----
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room vislab >/dev/null
settle 12
shot vislab_room
if tap_retry "Send to Studio" 8; then say "PASS VisLab's top bar has Send to Studio"; else say "FAIL VisLab's top bar has no Send to Studio (vislab_room.png)"; fi
answer_new_project vislab
if studio_opened; then say "PASS Studio opened after VisLab's Send to Studio"; else say "FAIL Studio did not open from VisLab"; fi
settle 6
shot vislab_landed
P=$(newest_project)
adb shell "run-as $PKG cat files/faditor/projects/$P/project.json" > "$OUT/vislab_project.json" 2>/dev/null
python3 - "$OUT/vislab_project.json" "$before" "$P" <<'PY' | tee -a "$OUT/result.txt"
import json, sys
path, before, now = sys.argv[1:4]
print(("PASS" if now and now != before else "FAIL") + " a new project was made (%s)" % now)
try:
    p = json.load(open(path))
except Exception as e:
    print("FAIL the new project could not be read (%s)" % e); sys.exit(0)
tl = p.get("timeline", {})
waves = [w for w in tl.get("waveformOverlays", []) if w.get("visLook")]
songs = tl.get("audioClips", [])
print(("PASS" if len(waves) == 1 else "FAIL") + " it holds one visualiser drawn by the VisLab look (%d)" % len(waves))
print(("PASS" if len(songs) == 1 else "FAIL") + " it holds the song VisLab was playing (%s)" % [s.get("label") for s in songs])
if waves and songs:
    print(("PASS" if waves[0].get("audioSourceRef") == songs[0].get("id") else "FAIL") + " the visualiser moves with that song")
PY

# the look's own Use in Studio: VisLab's drawer (Edit) footer "This look"
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room vislab >/dev/null
settle 10
tap_retry "Edit" 6; settle 3
for i in 1 2 3 4 5 6; do swipe 540 1900 540 700 300; settle 1; done
shot vislab_footer
if tap_retry "Use in Studio" 4; then
    say "PASS the look's footer has Use in Studio"
    answer_new_project footer
    if studio_opened; then say "PASS Use in Studio opened Studio"; else say "FAIL Use in Studio did not open Studio"; fi
else
    say "FAIL no Use in Studio in the look's footer (vislab_footer.png)"
fi

# ---- TextLab ----
before=$(newest_project)
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room textlab >/dev/null
settle 15
shot textlab_room
if tap_retry "Send to Studio" 8; then say "PASS TextLab's top bar has Send to Studio"; else say "FAIL TextLab's top bar has no Send to Studio (textlab_room.png)"; fi
answer_new_project textlab
if studio_opened; then say "PASS Studio opened after TextLab's Send to Studio"; else say "FAIL Studio did not open from TextLab"; fi
settle 6
shot textlab_landed
P=$(newest_project)
adb shell "run-as $PKG cat files/faditor/projects/$P/project.json" > "$OUT/textlab_project.json" 2>/dev/null
python3 - "$OUT/textlab_project.json" "$before" "$P" <<'PY' | tee -a "$OUT/result.txt"
import json, sys
path, before, now = sys.argv[1:4]
print(("PASS" if now and now != before else "FAIL") + " a new project was made (%s)" % now)
try:
    p = json.load(open(path))
except Exception as e:
    print("FAIL the new project could not be read (%s)" % e); sys.exit(0)
ts = [t for t in p.get("timeline", {}).get("textOverlays", []) if t.get("textLook")]
print(("PASS" if len(ts) == 1 else "FAIL") + " it holds one title wearing the TextLab look (%d)" % len(ts))
if ts:
    print(("PASS" if ts[0].get("layerId") else "FAIL") + " the title is on its own lane")
PY

adb logcat -d -t 400 | grep -E "FATAL|AndroidRuntime" | head -20
fails=$(grep -c '^FAIL' "$OUT/result.txt" || true)
echo "ROOM_SEND_BUTTONS: $(grep -c '^PASS' "$OUT/result.txt" || true) passed, $fails failed"
[ "$fails" = "0" ]
