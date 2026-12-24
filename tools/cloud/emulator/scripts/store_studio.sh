# SH2-g: Studio for the store pictures, on our own things only: JoyBrush's fox being painted (assets/store/painting.mp4), our two
# lobby films, the demo song and a TitleScreen title; then Joybot (a pretend AI service, no key) really cuts and fades that film.
# Raw screens: studio_*, chat_*. tools/show/compose_store_shots.py lays them out. Sourced by run.sh.
# limit: 1800
. "$HERE_LIB/lib_joybot.sh"
adb shell settings put global sysui_demo_allowed 1
dm() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null 2>&1; }
bar() { dm enter; dm clock -e hhmm 1200; dm battery -e level 100 -e plugged false; dm network -e wifi show -e level 4 -e mobile hide; dm notifications -e visible false; sleep 1; }
snap() { bar; shot "$1"; }
REPO="$HERE_LIB/../../.."; A="$REPO/app/src/main/assets"; ID=store-fox-film
through_intro; settle 3
point_at "$LOCAL_AI"
python3 - "$A" > /tmp/project.json <<'PY'
import json, sys
def clip(i, f, ms, **k):
    return dict({"id": i, "sourceUri": "project://" + f, "imageClip": False, "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": ms, "speedMultiplier": 1.0,
        "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0,
        "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}, **k)
clips = [clip("fox-1", "Fox_painting.mp4", 6200), clip("fox-2", "Music.mp4", 8000), clip("fox-3", "Title.mp4", 6000)]
look = json.load(open(sys.argv[1] + "/textlab/looks/gold-crown.text.json", encoding="utf-8"))
title = {"id": "fox-title", "text": "FOXFIRE", "colorInt": -1, "centerX": 0.5, "centerY": 0.17, "sizeFraction": 0.16, "rotationDeg": 0.0, "startMs": 600, "endMs": 6200, "zIndex": 2,
         "textLook": {"key": "gold-crown", "name": "Gold Crown", "look": look, "light": "sway"}}
sub = {"id": "fox-sub", "text": "a little film", "colorInt": -1, "centerX": 0.5, "centerY": 0.26, "sizeFraction": 0.045, "rotationDeg": 0.0, "startMs": 1600, "endMs": 6200, "zIndex": 3}
items = [{"id": c["id"], "timelineStartMs": 0, "zHint": 0, "blendMode": "NORMAL", "payloadKind": "clip", "payloadId": c["id"]} for c in clips]
print(json.dumps({"schemaVersion": 7, "id": "store-fox-film", "name": "Foxfire", "createdAt": 1795889329454, "lastModified": 1795889706543,
    "timeline": {"clips": clips, "rippleMode": "ripple", "textOverlays": [title, sub], "spriteOverlays": [],
        "audioClips": [{"id": "fox-song", "sourceUri": "project://Song.m4a", "sourceDurationMs": 20000, "inPointMs": 0, "outPointMs": 20000, "offsetMs": 0, "volumeLevel": 1.0}],
        "layers": {"masterTrack": {"id": "master", "kind": "MASTER", "name": "Master", "zIndex": 0, "collapsed": False, "hidden": False, "locked": False, "muted": False, "items": items},
            "layers": [], "audioTracks": [], "trackDefs": []}},
    "canvasPreset": "9_16", "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}, "spriteSheets": []}))
PY
P=files/faditor/projects/$ID
adb shell run-as "$PKG" mkdir -p "$P"
put() { adb push "$1" "/data/local/tmp/$2" >/dev/null; adb shell chmod 644 "/data/local/tmp/$2"; adb shell run-as "$PKG" cp "/data/local/tmp/$2" "$P/$2"; }
put "$HERE_LIB/assets/store/painting.mp4" Fox_painting.mp4; put "$A/lobby_demos/musicscape.mp4" Music.mp4; put "$A/lobby_demos/titlescreen.mp4" Title.mp4
put "$A/vislab/demo/vislab_demo.m4a" Song.m4a; put /tmp/project.json project.json
adb shell run-as "$PKG" ls -la "$P"
studio() { adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$ID" >/dev/null; settle "${1:-25}"; tap_text "=Got it" >/dev/null 2>&1; }
studio; snap studio_0; dump studio_0; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80 > "$OUT/studio_controls.txt"
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "editor_timeline_view" | head -1); set -- $XY; Y=${2:-1700}
for k in 1 2 3 4; do adb shell input swipe 800 "$Y" 560 "$Y" 700; settle 12; snap "studio_at_$k"; done
serve cut <<'J'
[{"calls": [{"name": "get_project_state", "args": {}}]},
 {"calls": [{"name": "remove_span", "args": {"clipId": "fox-1", "startMs": 0, "endMs": 1000}}]},
 {"calls": [{"name": "add_transition", "args": {"type": "CROSS_DISSOLVE", "durationMs": 600, "clipIndex": 0}}]},
 {"calls": [{"name": "add_transition", "args": {"type": "CROSS_DISSOLVE", "durationMs": 600, "clipIndex": 1}}]},
 {"text": "Done. I cut the empty second at the start and put a soft fade between your clips."}]
J
ask "Cut the empty start and fade between my clips" STUDIO --es chat_project "$ID" --ez over_studio true
wait_file "$W/finished" 150 || res "FAIL the talk did not finish"
settle 8; snap chat_done; cp /tmp/ui.xml "$OUT/chat.xml" 2>/dev/null
adb shell input swipe 540 1300 540 900 500; settle 3; snap chat_lower
key KEYCODE_BACK; settle 12; snap studio_after
for k in 1 2 3; do adb shell input swipe 800 "$Y" 560 "$Y" 700; settle 10; snap "studio_after_$k"; done
adb shell "run-as $PKG cat $P/project.json" > "$OUT/after.json"
grep -c CROSS_DISSOLVE "$OUT/after.json" | sed 's/^/INFO fades: /' | tee -a "$R"
[ "$(adb logcat -d | grep -c 'FATAL EXCEPTION')" = 0 ] || { adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -30 | tee "$OUT/crash.txt"; false; }
