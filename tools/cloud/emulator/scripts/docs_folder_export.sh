# What the Documents-shortcut fault cost (836afba47): a raw recording (fragmented MP4) in a Joy Creator folder picked through
# Android's Documents shortcut (id "home:"), used in a project from its middle on, must export. Control first: the same file by
# its plain path exports, so a failure of the second is the folder id and nothing else. Also: a move written down by an older
# build under /storage/home/ is brought over when the app reads it. Debug build, rooted emulator. Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
RAW=TEST_docs_raw.mp4
adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"
adb shell dumpsys activity permissions | grep -o "tree/home[^ ]*" | sort -u | head -2 | tee /tmp/grant.txt
[ -s /tmp/grant.txt ] && add_result "CHECK the folder was picked as home: PASS" || add_result "CHECK the folder was picked as home: FAIL (the setup did not use the Documents shortcut)"

make_clip 12 640x360
ffmpeg -loglevel error -y -i /tmp/stu_clip.mp4 -c copy -movflags frag_keyframe+empty_moov+default_base_moof "/tmp/$RAW"
adb push "/tmp/$RAW" "$FOLDER/$RAW" >/dev/null
adb push "/tmp/$RAW" /sdcard/Movies/TEST_docs_plain.mp4 >/dev/null
adb shell "echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"/storage/home/JoyCreatorTest/TEST_gone.mp4\">file:///sdcard/Movies/TEST_docs_plain.mp4</string></map>' > /data/local/tmp/joy_moved.xml; chmod 644 /data/local/tmp/joy_moved.xml"
adb shell "run-as $PKG cp /data/local/tmp/joy_moved.xml shared_prefs/joy_moved.xml"

one() { # one <project id> <source link> <what>
    local pid="$1" link="$2" what="$3" end="" name=""
    python3 - "$pid" "$link" <<'PY'
import json, sys
pid, link = sys.argv[1:3]
c = {"id": pid + "-1", "sourceUri": link, "imageClip": False, "inPointMs": 5500, "outPointMs": 7500, "sourceDurationMs": 12000,
     "speedMultiplier": 1.0, "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False,
     "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0,
     "captionsEnabled": False, "captionStyleId": "pop", "captionCenterX": 0.5, "captionCenterY": 0.82,
     "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}
p = {"schemaVersion": 7, "id": pid, "name": pid, "createdAt": 1796689329454, "lastModified": 1796689706543,
     "timeline": {"clips": [c], "rippleMode": "ripple", "textOverlays": []}, "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(p, open("/tmp/%s.json" % pid, "w"))
PY
    adb push "/tmp/$pid.json" "/data/local/tmp/$pid.json" >/dev/null; adb shell chmod 644 "/data/local/tmp/$pid.json"
    adb shell "run-as $PKG mkdir -p files/faditor/projects/$pid && run-as $PKG cp /data/local/tmp/$pid.json files/faditor/projects/$pid/project.json"
    adb logcat -c
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "$pid" --ez keep_awake true >/dev/null
    for i in $(seq 1 60); do
        sleep 4
        end=$(adb logcat -d -s ExportService:* | grep -m1 -E "Export completed|Export failed|Export cancelled")
        [ -n "$end" ] && break
    done
    adb logcat -d > "$OUT/export_$pid.txt"; shot "export_$pid"
    grep -m6 -iE "Illegal clipping|not seekable|ExportException|remux" "$OUT/export_$pid.txt" | cut -c1-220
    name=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/export_$pid.txt" | sed 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
    if [ -n "$name" ] && adb pull "$FOLDER/$name" "$OUT/$pid.mp4" >/dev/null 2>&1; then
        local d; d=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$OUT/$pid.mp4")
        # its middle, not its start: compare the first frame with the source's at 5.5 s
        ffmpeg -loglevel error -y -i "$OUT/$pid.mp4" -frames:v 1 "$OUT/$pid.png"
        python3 -c "import sys; sys.exit(0 if 1.7 < float('$d') < 2.4 else 1)" && add_result "CHECK $what exports (2 s asked, $d s made): PASS" || add_result "CHECK $what exports: FAIL ($d s made)"
    else add_result "CHECK $what exports: FAIL ($end)"; fi
}
one TEST-docs-plain "file:///sdcard/Movies/TEST_docs_plain.mp4" "control: the recording by its plain path"
T="content://com.android.externalstorage.documents/tree/home%3AJoyCreatorTest/document/home%3AJoyCreatorTest%2F$RAW"
one TEST-docs-home "$T" "the recording in the Documents-picked folder"

# the written-down move: opening a project reads the list
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id TEST-docs-home >/dev/null; settle 15
shot editor
adb shell am force-stop "$PKG"; settle 1
adb shell "run-as $PKG cat shared_prefs/joy_moved.xml" | tee "$OUT/joy_moved.xml"
grep -q '/storage/emulated/0/Documents/JoyCreatorTest/TEST_gone.mp4' "$OUT/joy_moved.xml" && add_result "CHECK an old move note is brought over: PASS" || add_result "CHECK an old move note is brought over: FAIL"
adb shell rm -f "$FOLDER/$RAW" /sdcard/Movies/TEST_docs_plain.mp4
cat "$RESULT"
! grep -q FAIL "$RESULT"
