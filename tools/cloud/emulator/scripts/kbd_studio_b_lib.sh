# Shared helpers for the kbd_studio_b* keyboard checks (sourced, not run on its own).
# Seeds Studio projects straight into the app's files, opens the editor by activity extra, then the scripts tap
# the way a user would.
. "$HERE_LIB/lib_app.sh"
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
trap 'adb shell settings put system user_rotation 0; adb shell settings put system accelerometer_rotation 1' EXIT
ED="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"

rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 5; }
list_ui() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/list_$1.txt"; }
see() { shot "$1"; list_ui "$1"; }
kbd_state() { adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1; }
note_kbd() { echo "$1: $(kbd_state)" >> "$OUT/real.txt"; echo "$1: $(kbd_state)"; see "$1"; }
close_kbd() { adb shell dumpsys input_method | grep -q 'mInputShown=true' && { key 4; settle 2; }; }

# box_point [n]: centre of the n-th EditText on screen (default 0)
box_point() {
    dump
    python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
boxes = [n for n in root.iter("node") if n.get("class", "").endswith("EditText")]
k = int(sys.argv[2])
if -len(boxes) <= k < len(boxes):
    x0, y0, x1, y1 = map(int, re.findall(r"[0-9]+", boxes[k].get("bounds")))
    print((x0 + x1) // 2, (y0 + y1) // 2)
PY
}
# typing <tag> [n]: tap into the n-th text box, then record the keyboard state and a picture
typing() {
    local xy
    xy=$(box_point "${2:-0}")
    if [ -z "$xy" ]; then echo "$1: NO TEXT BOX FOUND" >> "$OUT/real.txt"; echo "$1: NO TEXT BOX"; see "$1_nobox"; return 1; fi
    echo "$1: box at $xy"
    adb shell input tap $xy
    settle 4
    note_kbd "$1"
}

# seed_projects: fresh install -> intro -> project files in the app. Projects:
#   kbd-b-main  a video clip with a transcript, a sound, a picture layer, two titles, a sprite
#   kbd-b-slide one generated slide
seed_projects() {
    through_intro
    adb shell am force-stop "$PKG"
    adb shell screenrecord --size 720x1280 --time-limit 12 /data/local/tmp/kb_v.mp4 &
    local rec=$!
    local i
    for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent 3; sleep 1; done
    wait $rec
    adb shell chmod 644 /data/local/tmp/kb_v.mp4
    make_test_png /tmp/kb_pic.png
    python3 - <<'PY'
import json, math, struct, wave
w = wave.open('/tmp/kb_a.wav', 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(22050)
w.writeframes(struct.pack('<%dh' % (22050 * 10), *[int(9000 * math.sin(i * 0.12)) for i in range(22050 * 10)])); w.close()

words = "hello there this is a short test of the words on the timeline for the keyboard check today".split()
tw = [{"t": t, "s": 200 + i * 450, "e": 600 + i * 450} for i, t in enumerate(words)]

def clip(cid, uri, image, ms):
    return {"id": cid, "sourceUri": uri, "imageClip": image, "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": ms,
            "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
            "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0,
            "loopBeforeMs": 0, "loopAfterMs": 0}

def project(pid, name, clips, extra_tl, extra=None):
    tl = {"clips": clips, "rippleMode": "ripple"}
    tl.update(extra_tl)
    p = {"schemaVersion": 7, "id": pid, "name": name, "createdAt": 1796689329454, "lastModified": 1796689706543,
         "timeline": tl, "canvasPreset": "original",
         "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
    p.update(extra or {})
    json.dump(p, open('/tmp/%s.json' % pid, 'w'))

v = clip("kb-clip-1", "project://v.mp4", False, 8000)
v["transcripts"] = [{"id": "kb-tr", "label": "Transcript", "engine": "vosk", "words": tw}]
v["activeTranscript"] = 0
audio = [{"id": "kb-audio", "sourceUri": "project://a.wav", "sourceDurationMs": 10000, "inPointMs": 0,
          "outPointMs": 8000, "offsetMs": 0, "volumeLevel": 1.0, "label": "Test sound"}]
pic = {"id": "kb-picture", "text": "pic", "colorInt": -1, "centerX": 0.5, "centerY": 0.3, "sizeFraction": 0.4,
       "imageUri": "project://pic.png", "imageAspect": 1.0, "startMs": 0, "endMs": 8000}
def title(tid, words_, cy):
    return {"id": tid, "text": words_, "colorInt": -1, "centerX": 0.5, "centerY": cy, "sizeFraction": 0.08,
            "startMs": 0, "endMs": 8000, "layerId": None}
sprite = [{"id": "kb-star", "sheetId": "kb-stars", "name": "Star", "centerX": 0.8, "centerY": 0.12,
           "sizeFraction": 0.15, "cellAspect": 1.0, "frameTrack": [{"t": 0, "c": 0}]}]
sheets = [{"id": "kb-stars", "name": "Stars", "sheetUri": "project://pic.png", "cols": 4, "rows": 4, "fps": 8.0,
           "pivotX": 0.5, "pivotY": 0.5}]
project("kbd-b-main", "Kbd main", [v], {"audioClips": audio, "textOverlays": [pic], "spriteOverlays": sprite},
        {"spriteSheets": sheets})
project("kbd-b-text-mid", "Kbd text mid", [clip("kb-c", "project://v.mp4", False, 8000)],
        {"textOverlays": [title("kb-t-mid", "MIDDLE WORDS", 0.5)]})
project("kbd-b-text-low", "Kbd text low", [clip("kb-c", "project://v.mp4", False, 8000)],
        {"textOverlays": [title("kb-t-low", "LOW WORDS", 0.92)]})
slide = clip("kb-slide", "project://pic.png", True, 5000)
slide["generatedSource"] = {"kind": "html", "mode": "slide",
    "htmlUri": "/data/data/com.fadcam.beta/files/faditor/projects/kbd-b-slide/slide.html",
    "contentHash": "kbtest", "authoredDurationMs": 5000, "width": 720, "height": 1280}
project("kbd-b-slide", "Kbd slide", [slide], {})
open('/tmp/slide.html', 'w').write("<!doctype html><html><body style='background:#123;color:#fff'>\n"
    + "".join("<p>line %d of the slide</p>\n" % i for i in range(1, 40)) + "</body></html>\n")
PY
    adb push /tmp/kb_a.wav /data/local/tmp/kb_a.wav >/dev/null
    adb push /tmp/kb_pic.png /data/local/tmp/kb_pic.png >/dev/null
    adb push /tmp/slide.html /data/local/tmp/kb_slide.html >/dev/null
    local p d
    for p in kbd-b-main kbd-b-text-mid kbd-b-text-low kbd-b-slide; do
        adb push "/tmp/$p.json" "/data/local/tmp/$p.json" >/dev/null
        d=files/faditor/projects/$p
        adb shell "run-as $PKG mkdir -p $d && run-as $PKG cp /data/local/tmp/$p.json $d/project.json && run-as $PKG cp /data/local/tmp/kb_v.mp4 $d/v.mp4 && run-as $PKG cp /data/local/tmp/kb_a.wav $d/a.wav && run-as $PKG cp /data/local/tmp/kb_pic.png $d/pic.png && run-as $PKG cp /data/local/tmp/kb_slide.html $d/slide.html"
    done
    # what the app itself shows the first time must not be in the way
    adb logcat -c
}

open_project() {
    adb shell am force-stop "$PKG"
    settle 2
    adb shell am start -n "$ED" --es faditor_project_id "$1" >/dev/null
    settle 12
    tap_text "Got it" >/dev/null 2>&1 && settle 2
    return 0
}

# tool <id>: the bottom tool bar scrolls sideways; swipe until the tool is there, then tap it
tool() {
    local i hit y w
    for i in 1 2 3 4 5 6 7 8 9 10; do
        dump
        hit=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "$1" | head -1)
        if [ -n "$hit" ]; then tap_text "$1"; settle 4; return 0; fi
        # swipe along the tool bar: take the height of whatever tool is on screen
        y=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if "id/tool_" in n.get("resource-id", ""):
        a = list(map(int, re.findall(r"[0-9]+", n.get("bounds"))))
        if a[3] > a[1]:
            print((a[1] + a[3]) // 2)
            break
PY
)
        w=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
n = ET.parse(sys.argv[1]).getroot().find("node")
print(re.findall(r"[0-9]+", n.get("bounds"))[2])
PY
)
        swipe $(( ${w:-1080} * 8 / 10 )) "${y:-2112}" $(( ${w:-1080} * 2 / 10 )) "${y:-2112}" 500
        settle 1
    done
    echo "TOOL NOT FOUND: $1"; see "notool_$1"; return 1
}
dtap() { adb shell "input tap $1 $2; input tap $1 $2"; }
# turned: rotate to landscape with the app already on screen, and say what the display really did
turned() { rot 1; echo "rotation: $(adb shell dumpsys window | grep -o 'mCurrentRotation=[A-Z0-9_]*' | head -1)"; }

finish_script() {
    adb logcat -d -s AndroidRuntime:E > "$OUT/crash_logcat.txt"
    cat "$OUT/real.txt" 2>/dev/null
    grep -q "FATAL EXCEPTION" "$OUT/crash_logcat.txt" && echo "CRASH: see crash_logcat.txt"
    return 0
}
