# Shared helpers for the STU-5e export timing and STU-6a effect playback timing checks (sourced, not run on its own).
# Seeds "TEST stu..." Studio projects straight into the app's files (one clip, N titles and pictures, an optional
# effect card on the clip), so a check needs no taps to build its project. The same projects are made by the Note 9
# queue scripts (tools/phone-queue-scripts/stu5e_export_timing.ps1, stu6a_fx_timing.ps1).
# On the emulator the numbers are meaningless (software GPU and encoder): these runs only prove the flow.
. "$HERE_LIB/lib_app.sh"
EXPORT_DEBUG="$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity"
PROBE="$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe"
RESULT="$OUT/result.txt"
: > "$RESULT"
add_result() { echo "$1" | tee -a "$RESULT"; }

# make_clip <seconds> <WxH>: a moving test picture with a tone, /tmp/stu_clip.mp4
make_clip() {
    command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
    ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=$2:rate=30:duration=$1" -f lavfi -i "sine=frequency=440:duration=$1" \
        -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 30 -c:a aac -shortest /tmp/stu_clip.mp4
    ls -l /tmp/stu_clip.mp4
    make_test_png /tmp/stu_pic.png
    adb push /tmp/stu_clip.mp4 /data/local/tmp/stu_clip.mp4 >/dev/null
    adb push /tmp/stu_pic.png /data/local/tmp/stu_pic.png >/dev/null
    adb shell chmod 644 /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png
}

# seed_project <id> <name> <durationMs> <layers> <fxId|none> <exportFileName>
#   media go into the project as <exportFileName prefix up to the 3rd "_">clip.mp4 / pic.png (TEST_stu6a_clip.mp4), so a
#   copy the app may make in the Joy Creator folder is found by name and removed at the end
#   layers: that many overlays over the whole clip, alternating a title and a picture (3 = 2 titles + 1 picture)
seed_project() {
    python3 - "$@" <<'PY'
import json, sys
pid, name, dur, layers, fx, outname = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]), sys.argv[5], sys.argv[6]
mp = "_".join(outname.split("_")[:2]) + "_"
clip = {"id": pid + "-clip", "sourceUri": "project://" + mp + "clip.mp4", "imageClip": False, "inPointMs": 0, "outPointMs": dur,
        "sourceDurationMs": dur, "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0,
        "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
        "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
        "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0,
        "loopBeforeMs": 0, "loopAfterMs": 0}
if fx != "none":
    clip["fx"] = {"cards": [{"id": fx, "slot": 0}], "nextSlot": 1}
overlays = []
for i in range(layers):
    cy = 0.12 + 0.76 * i / max(1, layers - 1)
    cx = 0.3 if i % 2 == 0 else 0.7
    if i % 2 == 0:
        overlays.append({"id": "%s-title-%d" % (pid, i), "text": "TEST LAYER %d" % (i + 1), "colorInt": -1,
                         "centerX": cx, "centerY": cy, "sizeFraction": 0.07, "startMs": 0, "endMs": dur, "layerId": None})
    else:
        overlays.append({"id": "%s-pic-%d" % (pid, i), "text": "pic", "colorInt": -1, "centerX": cx, "centerY": cy,
                         "sizeFraction": 0.25, "imageUri": "project://" + mp + "pic.png", "imageAspect": 1.0,
                         "startMs": 0, "endMs": dur})
tl = {"clips": [clip], "rippleMode": "ripple", "textOverlays": overlays}
p = {"schemaVersion": 7, "id": pid, "name": name, "createdAt": 1796689329454, "lastModified": 1796689706543,
     "timeline": tl, "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False,
                        "outputFileName": outname}}
json.dump(p, open("/tmp/%s.json" % pid, "w"))
PY
    adb push "/tmp/$1.json" "/data/local/tmp/$1.json" >/dev/null
    local d="files/faditor/projects/$1" mp
    mp="$(echo "$6" | cut -d_ -f1-2)_"
    adb shell "run-as $PKG mkdir -p $d && run-as $PKG cp /data/local/tmp/$1.json $d/project.json && run-as $PKG cp /data/local/tmp/stu_clip.mp4 $d/${mp}clip.mp4 && run-as $PKG cp /data/local/tmp/stu_pic.png $d/${mp}pic.png"
    adb shell "run-as $PKG ls -l $d"
}

# remove_project <id>: only the project folder this check made, and the lobby hero's note of its export
remove_project() {
    case "$1" in TEST-stu*) ;; *) echo "refusing to remove $1"; return 1 ;; esac
    adb shell "run-as $PKG rm -rf files/faditor/projects/$1 files/hero/exports/$1.txt"
    adb shell rm -f "/data/local/tmp/$1.json"
}

# remove_exports <prefix>: exported files named <prefix>* anywhere on shared storage (only ours start with TEST_stu)
remove_exports() {
    case "$1" in TEST_stu*) ;; *) echo "refusing to remove $1"; return 1 ;; esac
    adb shell "find /sdcard/ -name '$1*' -type f 2>/dev/null" | tr -d '\r' | while read -r f; do
        [ -n "$f" ] && { echo "removing export $f"; adb shell rm -f "'$f'"; }
    done
}

probe() { adb shell am broadcast -n "$PROBE" "$@" >/dev/null; settle 2; }
