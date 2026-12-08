# Shared helpers for the Studio pop-up keyboard checks (rows 1-24, 34, 36 of tasks/audits/POPUP_TEXTBOXES_20261207.md).
# Sourced by kbd_studio_a_*.sh. Seeds one project (a video clip with two transcript versions and an effect, a sound
# with a transcript, a title) and opens it in the Studio.
. "$HERE_LIB/lib_app.sh"
adb shell settings put secure show_ime_with_hard_keyboard 1
trap 'adb shell settings put system user_rotation 0' EXIT

PID_KBD=emu-kbd-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"

make_media() {
    python3 - /tmp/tone.wav <<'PY'
import math, struct, sys, wave
w = wave.open(sys.argv[1], "wb")
w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
w.writeframes(b"".join(struct.pack("<h", int(3000 * math.sin(i * 2 * math.pi * 330 / 16000))) for i in range(16000 * 20)))
w.close()
PY
    adb push /tmp/tone.wav /data/local/tmp/kbd_tone.wav >/dev/null
    if command -v ffmpeg >/dev/null 2>&1; then
        ffmpeg -loglevel error -y -f lavfi -i testsrc=size=720x1280:rate=30:duration=20 -f lavfi -i sine=frequency=440:duration=20 \
            -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest /tmp/clip.mp4 && echo "video from ffmpeg"
        adb push /tmp/clip.mp4 /data/local/tmp/kbd_clip.mp4 >/dev/null
    else
        echo "video from screenrecord"
        adb shell "screenrecord --time-limit 20 /data/local/tmp/kbd_clip.mp4 &
            for i in 1 2 3 4 5 6 7 8 9 10 11 12; do input swipe 300 600 800 1600 700; input swipe 800 1600 300 600 700; done; wait"
        settle 3
    fi
    adb shell chmod 644 /data/local/tmp/kbd_clip.mp4 /data/local/tmp/kbd_tone.wav
    adb shell ls -l /data/local/tmp/kbd_clip.mp4
}

make_project() {
    python3 - /tmp/kbd_project.json <<'PY'
import json, sys
words = ("this is a short test of the transcript panel and it has enough words to make a few paragraphs on the screen "
         "so that every box in the studio can be opened the way a person would open it today").split()
def tr(tid, label, engine):
    out = []
    for i, w in enumerate(words):
        d = {"t": w, "s": 200 + i * 450, "e": 200 + i * 450 + 400}
        if i in (11, 23):
            d["b"] = True
        out.append(d)
    return {"id": tid, "label": label, "engine": engine, "words": out}
clip = {"id": "kbd-clip", "sourceUri": "project://clip.mp4", "inPointMs": 0, "outPointMs": 20000, "sourceDurationMs": 20000,
        "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False,
        "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0,
        "transcripts": [tr("tv1", "First", "vosk"), tr("tv2", "Second", "whisper")], "activeTranscript": 0,
        "captionsEnabled": True, "captionStyleId": "pop", "captionCenterX": 0.5, "captionCenterY": 0.82,
        "captionSizeFraction": 0.06, "fx": {"cards": [{"id": "invert", "slot": 0}], "nextSlot": 1}}
audio = {"id": "kbd-audio", "sourceUri": "project://tone.wav", "inPointMs": 0, "outPointMs": 15000, "sourceDurationMs": 20000,
         "offsetMs": 1500, "volumeLevel": 1.0, "label": "Tone", "transcripts": [tr("av1", "Voice", "vosk")],
         "activeTranscript": 0, "captionsEnabled": True, "captionStyleId": "pop", "captionCenterX": 0.5,
         "captionCenterY": 0.3, "captionSizeFraction": 0.05}
text = {"id": "kbd-text", "text": "HELLO", "colorInt": -1, "centerX": 0.5, "centerY": 0.35, "sizeFraction": 0.12,
        "startMs": 0, "endMs": 12000}
d = {"schemaVersion": 7, "id": "emu-kbd-0001", "name": "Keyboard check", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [clip], "rippleMode": "ripple", "audioClips": [audio], "textOverlays": [text]},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
    adb push /tmp/kbd_project.json /data/local/tmp/kbd_project.json >/dev/null
}

# seed: once per emulator
seed() {
    through_intro
    adb shell am force-stop "$PKG"; settle 2
    make_media
    make_project
}

# fresh [rotation]: a clean copy of the project, opened in the Studio, held upright (0) or sideways (1)
fresh() {
    adb shell am force-stop "$PKG"; settle 1
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "${1:-0}"
    local P=files/faditor/projects/$PID_KBD
    adb shell "run-as $PKG rm -rf files/faditor/projects/emu-kbd-0001; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/kbd_project.json $P/project.json && run-as $PKG cp /data/local/tmp/kbd_clip.mp4 $P/clip.mp4 && run-as $PKG cp /data/local/tmp/kbd_tone.wav $P/tone.wav"
    adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null
    settle 10
    if has "Got it"; then tap_text "Got it"; settle 2; fi
}

# A dump that never reads a stale file: a screen that keeps moving can make uiautomator give up.
dump() {
    local i
    : > /tmp/ui.xml
    for i in 1 2 3; do
        adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<hierarchy" /tmp/ui.xml && break
        : > /tmp/ui.xml
        sleep 1
    done
    grep -q "<hierarchy" /tmp/ui.xml || echo "DUMP FAILED"
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
    return 0
}
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | grep -qv '^0$'; }
list_ui() { dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/list_$1.txt"; }
look() { shot "$1"; list_ui "$1"; }
# go <needle> [settle]: tap it, or say it is missing
go() { if tap_text "$1"; then settle "${2:-2}"; return 0; fi; echo "MISSING '$1'"; return 1; }

# box_point [n]: the centre of the n-th EditText on screen
box_point() {
    dump >/dev/null
    python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
boxes = [n for n in root.iter("node") if n.get("class", "").endswith("EditText")]
n = int(sys.argv[2])
if n < len(boxes):
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", boxes[n].get("bounds")))
    print((x0 + x1) // 2, (y0 + y1) // 2)
PY
}
kbd_state() { adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1 | tr -d '\r'; }
note() { echo "$1" | tee -a "$OUT/real.txt"; }
# typing <tag> [n]: tap the n-th box as a person would, then picture it
typing() {
    local xy
    xy=$(box_point "${2:-0}")
    [ -z "$xy" ] && { settle 3; xy=$(box_point "${2:-0}"); }
    [ -z "$xy" ] && { settle 3; xy=$(box_point "${2:-0}"); }
    if [ -z "$xy" ]; then note "$1: NO TEXT BOX FOUND"; look "$1_nobox"; return 1; fi
    shot "$1_before"
    adb shell input tap $xy
    settle 6
    note "$1: $(kbd_state) box=$xy $(adb shell dumpsys input | grep -m1 -o 'SurfaceOrientation: [0-9]' | tr -d '\r')"
    shot "$1"
    return 0
}

# tool <resource id>: tap a button of the bottom tool row, sliding the row along until it is in sight
tool_xy() {
    dump >/dev/null
    python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("resource-id", "").endswith("/" + sys.argv[2]):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if x1 - x0 > 60:
            print((x0 + x1) // 2, (y0 + y1) // 2)
        break
PY
}
tool() {
    local i xy
    for i in 1 2 3 4 5 6 7 8 9 10; do
        xy=$(tool_xy "$1")
        if [ -n "$xy" ]; then
            settle 2; xy=$(tool_xy "$1")      # look again: the row may still have been coasting
            if [ -n "$xy" ]; then adb shell input tap $xy; echo "tool $1 at $xy"; settle 3; return 0; fi
        fi
        # a slow slide does not fling
        if [ "$ROT" = 1 ]; then swipe 1700 866 900 866 1500; else swipe 850 2112 350 2112 1500; fi
        settle 1
    done
    echo "MISSING tool $1"; return 1
}
# Places on the timeline (canvas-drawn, no nodes): text, cc, clip, sound
tl_xy() {
    if [ "$ROT" = 1 ]; then
        case "$1" in text) echo "1300 336";; cc) echo "1300 408";; clip) echo "1300 525";; sound) echo "1300 690";; esac
    else
        case "$1" in text) echo "700 1615";; cc) echo "700 1688";; clip) echo "800 1805";; sound) echo "800 1945";; esac
    fi
}
tl_tap() { adb shell input tap $(tl_xy "$1"); settle "${2:-2}"; }
tl_double() { local xy; xy=$(tl_xy "$1"); adb shell "input tap $xy & sleep 0.12; input tap $xy"; settle 4; }
tl_hold() { local xy; xy=$(tl_xy "$1"); hold $xy 900; settle 4; }

# run_rows "<rot list>" <row>...: each row upright and/or sideways from a freshly opened project. Route functions are
# r<row>, and may set BOXN (which text box to tap). A route that returns non-zero leaves a picture and its screen list.
run_rows() {
    local sides="$1"; shift
    local row side s
    for row in "$@"; do
        for side in $sides; do
            s=up; [ "$side" = 1 ] && s=side
            ROT=$side; BOXN=0
            echo "--- row $row $s"
            fresh "$side"
            if "r$row"; then
                typing "row${row}_$s" "$BOXN"
            else
                note "row${row}_$s: ROUTE STOPPED"; look "row${row}_${s}_stopped"
            fi
        done
    done
}
ROT=0
