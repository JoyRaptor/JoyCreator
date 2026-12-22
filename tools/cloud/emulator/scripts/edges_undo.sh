# HYG5-a 12-22: a project moved to Trash from its Library sheet comes back with Undo, whole. Emulator only. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
P=files/faditor/projects/TEST-film
there() { adb shell "run-as $PKG ls $P/project.json" 2>/dev/null | grep -q project.json; }
adb shell mkdir -p "$F/Clips"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=30:duration=8" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb push /tmp/s.mp4 "$F/Clips/TEST_film.mp4" >/dev/null
python3 - <<'PY'
import json
link = "content://com.android.externalstorage.documents/tree/home%3AJoyCreatorTest/document/home%3AJoyCreatorTest%2FClips%2FTEST_film.mp4"
c = {"id": "TU1", "sourceUri": link, "imageClip": False, "inPointMs": 0, "outPointMs": 8000, "sourceDurationMs": 8000, "speedMultiplier": 1.0,
     "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none",
     "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
     "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}
json.dump({"schemaVersion": 7, "id": "TEST-film", "name": "TEST film", "createdAt": 1796689329454, "lastModified": 1796689706543,
           "timeline": {"clips": [c], "rippleMode": "ripple", "textOverlays": []}, "canvasPreset": "original",
           "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}, open("/tmp/l.json", "w"))
PY
adb push /tmp/l.json /data/local/tmp/l.json >/dev/null; adb shell chmod 644 /data/local/tmp/l.json
adb shell "run-as $PKG mkdir -p files/faditor/projects/TEST-film && run-as $PKG cp /data/local/tmp/l.json files/faditor/projects/TEST-film/project.json"



adb shell am force-stop "$PKG"; launch_app; settle 9; overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 3; shot before
# The first run (51162966343) sat in the Studio throughout and took the Studio's own Undo button for the offer.
seen() { find_ui "$1" | grep -q .; }   # find_ui by itself always says yes
studio() { dump where; grep -q "btn_ripple_mode" /tmp/ui.xml; }
seen "=Search" || seen "Search by name" || { say "FAIL 0 the Library did not open"; exit 1; }
studio && { say "FAIL 0 this is the Studio, not the Library"; exit 1; }
seen "TEST film" || { say "FAIL 0 no TEST film card on the Library"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; exit 1; }
there && echo "the project is there before" || say "FAIL 0 the TEST project was not seeded"
adb shell "run-as $PKG cat $P/project.json" | tr -d '\r' > /tmp/before.json
# By place: the screen reading lists the lobby under the Library first, and its "TEST film" was held instead (51177272663).
hold 275 960 1200; settle 3
shot sheet; dump sheet; studio && { say "FAIL 0 holding the card opened the Studio"; exit 1; }
seen "Move to Trash" || python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "Move to Trash" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Move to Trash" >/dev/null 2>&1; }
settle 1; shot asked; tap_text "Tap again" >/dev/null 2>&1; settle 2; shot trashed
there && G=still || G=gone; echo "after Move to Trash: $G"
tap_text "=Undo" >/dev/null 2>&1 && U=1 || U=0
settle 5; shot undone; dump undone; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -24
[ "$G" = gone ] && say "PASS 1 Move to Trash takes the project away" || say "FAIL 1 the project is still there after Move to Trash"
[ "$U" = 1 ] && say "PASS 2 an Undo is offered" || say "FAIL 2 no Undo offered"
[ "$G$U" = gone1 ] || { cat "$RES"; echo "nothing was in the Trash, so Undo proves nothing"; exit 1; }
there && say "PASS 3 Undo brings the project back" || say "FAIL 3 the project did not come back"
adb shell "run-as $PKG cat $P/project.json" | tr -d '\r' > /tmp/after.json
python3 -c "import json; a, b = (json.load(open('/tmp/%s.json' % n)) for n in ('before', 'after')); assert a['timeline']['clips'][0]['sourceUri'] == b['timeline']['clips'][0]['sourceUri'] and a['name'] == b['name']" && say "PASS 4 with its name and clip" || say "FAIL 4 it came back changed"
echo "LOOK 5 undone: the project card is back in the picture"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
