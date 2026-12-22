# Edge hunt 12-22: five ways a person's work went, in the real app. Each failed before the fix (run it on
# claude/happy-pike-edges for the faults, claude/happy-pike-edges2 for the fixes). Emulator only. Sourced by run.sh.
#   1 Share a video that is already in the Joy Creator folder from the gallery, "Move into my folder": the only file went
#   2 the folder renamed and picked again: a project's links stayed dead
#   3 a note typed while the folder is out of reach, then Back: the words went
#   4 Move to Trash, Back to the lobby, then Undo: the app closed
#   5 a rename that changes only capitals: "couldn't rename", and the file was "Name (1)"
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
crashes() { adb logcat -d -b crash | grep -c "FATAL EXCEPTION"; }
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
listing() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-30}"; }

adb shell mkdir -p "$F/Clips"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1

echo "######## 1: Move a video that is already in the folder"
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1280x720:rate=30:duration=20" -vf noise=alls=40:allf=t -c:v libx264 -preset ultrafast -b:v 16M -minrate 16M -maxrate 16M -bufsize 16M -pix_fmt yuv420p /tmp/big.mp4
ls -l /tmp/big.mp4
adb push /tmp/big.mp4 "$F/Clips/TEST_big.mp4" >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///storage/emulated/0/Documents/JoyCreatorTest/Clips/TEST_big.mp4" >/dev/null; settle 6
ID=$(adb shell content query --uri content://media/external/video/media --projection _id:_data | tr -d '\r' | grep TEST_big | grep -oE '_id=[0-9]+' | cut -d= -f2 | head -1)
echo "gallery id: $ID"
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" -a android.intent.action.SEND -t video/mp4 --eu android.intent.extra.STREAM "content://media/external/video/media/$ID" --grant-read-uri-permission >/dev/null; settle 8
shot share_in; listing share_in
tap_text "Move into my folder" >/dev/null 2>&1 && say "PASS 1 the Move button was offered and tapped" || say "LOOK 1 no Move button"
settle 15; shot share_moved; listing share_moved
adb shell ls -lR "$F" | grep -i big
[ "$(adb shell "find $F -name '*big*.mp4' -not -path '*/.joycreator/*'" | grep -c big)" -ge 1 ] && say "PASS 1 the video is still in the folder" || say "FAIL 1 the only copy of the video is gone"
key 4; settle 2

echo "######## 2: the folder renamed and picked again"
adb shell am force-stop "$PKG"
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=4" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb push /tmp/s.mp4 "$F/Clips/TEST_link.mp4" >/dev/null
python3 - <<'PY'
import json
link = "content://com.android.externalstorage.documents/tree/home%3AJoyCreatorTest/document/home%3AJoyCreatorTest%2FClips%2FTEST_link.mp4"
c = {"id": "TL1", "sourceUri": link, "imageClip": False, "inPointMs": 0, "outPointMs": 4000, "sourceDurationMs": 4000, "speedMultiplier": 1.0,
     "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none",
     "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
     "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}
json.dump({"schemaVersion": 7, "id": "TEST-link", "name": "TEST link", "createdAt": 1796689329454, "lastModified": 1796689706543,
           "timeline": {"clips": [c], "rippleMode": "ripple", "textOverlays": []}, "canvasPreset": "original",
           "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}, open("/tmp/l.json", "w"))
PY
adb push /tmp/l.json /data/local/tmp/l.json >/dev/null; adb shell chmod 644 /data/local/tmp/l.json
adb shell "run-as $PKG mkdir -p files/faditor/projects/TEST-link && run-as $PKG cp /data/local/tmp/l.json files/faditor/projects/TEST-link/project.json"
adb shell mv "$F" "${F}Two"; settle 2
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.JoyFolderSetupActivity" >/dev/null; settle 7; shot renamed; listing renamed 14
tap_text "Reconnect the folder" >/dev/null 2>&1 && say "PASS 2 Reconnect is offered" || say "LOOK 2 no Reconnect"
settle 7; shot repick; listing repick 14
tap_text "JoyCreatorTestTwo" >/dev/null 2>&1 || { tap_text "=Documents" >/dev/null 2>&1; settle 3; tap_text "JoyCreatorTestTwo" >/dev/null 2>&1; }; settle 3; shot repick_in
tap_text "ALLOW ACCESS TO" >/dev/null 2>&1; settle 3; tap_text "=ALLOW" >/dev/null 2>&1; settle 20; shot reconnected; listing reconnected 14
adb shell "run-as $PKG cat files/faditor/projects/TEST-link/project.json" | tr -d '\r' > "$OUT/link_after.json"
grep -o "content://[^\"]*TEST_link[^\"]*" "$OUT/link_after.json" | head -2
grep -q 'JoyCreatorTestTwo%2FClips%2FTEST_link.mp4' "$OUT/link_after.json" && say "PASS 2 the project's clip follows the renamed folder" || say "FAIL 2 the project still points into the old folder"
F=${F}Two

echo "######## 3: a note typed while the folder is away"
adb shell "printf 'first line\n' > $F/TEST_note.md"
note() { adb shell am start -n "$PKG/com.fadcam.ui.library.DocEditActivity" --es doc_path TEST_note.md >/dev/null; settle 6; }
note; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1; key 123
adb shell input text "one"; settle 5
adb shell mv "$F" "${F}_out"; settle 1
adb shell input text "two"; settle 1; shot note_typed; key 4; settle 1; key 4; settle 4
adb shell mv "${F}_out" "$F"; settle 2
[ "$(adb shell grep -c one "$F/TEST_note.md" | tr -d '\r')" = 1 ] && say "PASS 3 what was typed before was saved" || say "LOOK 3 the first words are not in the file"
adb shell am force-stop "$PKG"; launch_app; settle 8; note; settle 5; shot note_again; key 4; settle 1; key 4; settle 4
adb shell cat "$F/TEST_note.md"
[ "$(adb shell grep -c two "$F/TEST_note.md" | tr -d '\r')" = 1 ] && say "PASS 3 the words typed while the folder was away are in the note" || say "FAIL 3 the words typed while the folder was away are gone"

echo "######## 4: Undo after leaving the Library"
adb push /tmp/s.mp4 "$F/Clips/TEST_undo.mp4" >/dev/null
adb shell am force-stop "$PKG"; launch_app; settle 9; overlay library 8
C0=$(crashes)
hold_text "TEST_undo" 1200; settle 3
tap_text "Move to Trash" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Move to Trash" >/dev/null 2>&1; }
settle 1; tap_text "Tap again" >/dev/null 2>&1; settle 2
dump undo; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Undo"); echo "Undo at '$XY'"
key 4; settle 1; shot undo_after_back
if [ -n "$XY" ]; then adb shell input tap $XY; settle 6; shot undone
    [ "$(crashes)" = "$C0" ] && say "PASS 4 Undo after Back does not close the app" || { say "FAIL 4 Undo after Back closes the app"; adb logcat -d -b crash | tail -30 > "$OUT/crash_undo.txt"; }
    adb shell ls "$F/Clips" | grep -q TEST_undo && say "PASS 4 the file is back in its place" || say "FAIL 4 the file is not back"
else say "LOOK 4 no Undo seen"; fi

echo "######## 5: only the capitals"
adb shell am force-stop "$PKG"; launch_app; settle 9; overlay library 8
hold_text "TEST_link" 1200; settle 3
tap_text "Rename" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Rename" >/dev/null 2>&1; }
settle 3; key 123; adb shell "input keyevent $(printf '67 %.0s' $(seq 1 30))" >/dev/null 2>&1; adb shell input text "test_LINK"; settle 1; shot caps
tap_text "=Rename" >/dev/null 2>&1; settle 6; shot caps_done; listing caps_done 20
adb shell ls "$F/Clips" | tee "$OUT/caps_files.txt"
grep -q '^test_LINK.mp4' "$OUT/caps_files.txt" && ! grep -q '(1)' "$OUT/caps_files.txt" && say "PASS 5 the file has the new capitals" || say "FAIL 5 a change of capitals only went wrong"

adb logcat -d -b crash > "$OUT/crash-buffer.txt"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
