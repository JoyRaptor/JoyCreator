# EDGE-a 12-22: a clip an export is reading cannot be renamed; once the export is done it can. Emulator only. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
ended() { adb logcat -d -s ExportService:* | grep -m1 -E "Export completed|Export failed|Export cancelled"; }
rename_to() { # the clip's own sheet, Rename, a new name; what the app says is in the picture and the listing
    overlay library 7; tap_text "=All" >/dev/null 2>&1; settle 2; hold_text "TEST_film" 1200; settle 3
    tap_text "Rename" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Rename" >/dev/null 2>&1; }
    settle 2; key 123; adb shell "input keyevent $(printf '67 %.0s' $(seq 1 30))" >/dev/null 2>&1
    adb shell input text "$1"; settle 1; shot "$2_typed"; tap_text "=Rename" >/dev/null 2>&1; settle 2; shot "$2"
    dump "$2"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -24; settle 3
}

adb shell mkdir -p "$F/Clips"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=30:duration=60" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb push /tmp/s.mp4 "$F/Clips/TEST_film.mp4" >/dev/null
python3 - <<'PY'
import json
link = "content://com.android.externalstorage.documents/tree/home%3AJoyCreatorTest/document/home%3AJoyCreatorTest%2FClips%2FTEST_film.mp4"
c = {"id": "TU1", "sourceUri": link, "imageClip": False, "inPointMs": 0, "outPointMs": 60000, "sourceDurationMs": 60000, "speedMultiplier": 1.0,
     "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none",
     "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
     "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}
json.dump({"schemaVersion": 7, "id": "TEST-film", "name": "TEST film", "createdAt": 1796689329454, "lastModified": 1796689706543,
           "timeline": {"clips": [c], "rippleMode": "ripple", "textOverlays": []}, "canvasPreset": "original",
           "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}, open("/tmp/l.json", "w"))
PY
adb push /tmp/l.json /data/local/tmp/l.json >/dev/null; adb shell chmod 644 /data/local/tmp/l.json
adb shell "run-as $PKG mkdir -p files/faditor/projects/TEST-film && run-as $PKG cp /data/local/tmp/l.json files/faditor/projects/TEST-film/project.json"


echo "######## 1: rename while the export reads it"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity" -e project_id TEST-film --ez keep_awake false >/dev/null; settle 6
rename_to TEST_other during
E1=$(ended); echo "export by now: [$E1]"
adb shell ls "$F/Clips"
if [ -n "$E1" ]; then say "LOOK 1 the export ended before the rename was tried: nothing shown"
elif adb shell ls "$F/Clips" | grep -q TEST_film.mp4; then say "PASS 1 the clip keeps its name while the export reads it"
else say "FAIL 1 the clip was renamed under the export"; fi
for _ in $(seq 1 60); do [ -n "$(ended)" ] && break; sleep 5; done
echo "export: $(ended)"
ended | grep -q completed && say "PASS 2 the export finished" || say "FAIL 2 the export did not finish"

echo "######## 3: the same rename once the export is done"
key 4; settle 1; rename_to TEST_other after
adb shell ls "$F/Clips"
adb shell ls "$F/Clips" | grep -q TEST_other.mp4 && say "PASS 3 it can be renamed afterwards" || say "FAIL 3 it cannot be renamed afterwards"
adb logcat -d | grep -i "LibraryActions\|ExportService" | tail -200 > "$OUT/app_log.txt"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
