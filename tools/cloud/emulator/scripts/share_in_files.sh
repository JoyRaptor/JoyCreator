# DR4-c: shares into Joy Creator that are not pictures. A .joybrush drawing lands at the top of the Joy Creator folder and
# is listed by Joy Brush (Open in Joy Brush); a .vis.json / .text.json look lands in Supplies/Looks (Open in VisLab /
# TextLab); a .grade.json look lands there with a "find it in your Library" note; a .joypack goes to the pack screen;
# a PDF is refused in plain words; a picture still lands as before. Each is fired at ShareInActivity the way another app
# does (ACTION_SEND with a stream), from files the app can read without a permission prompt.
# Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
S=/sdcard/Download/share_test
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }

# the files another app would share
python3 - <<'PY'
import json, zipfile
with zipfile.ZipFile("/tmp/Dino walk.joybrush", "w") as z:
    z.writestr("document.json", json.dumps({"id": "share-test-0001", "name": "Dino walk", "layers": [], "boards": []}))
with zipfile.ZipFile("/tmp/Neon nights.joypack", "w") as z:
    z.writestr("joypack.json", json.dumps({"format": "joy.pack/1", "id": "test.neon", "name": "Neon nights", "version": "1", "needs": "1", "contents": []}))
open("/tmp/Neon sign.vis.json", "w").write(json.dumps({"name": "Neon sign"}))
open("/tmp/Pink tube.text.json", "w").write(json.dumps({"name": "Pink tube"}))
open("/tmp/Warm sunset.grade.json", "w").write(json.dumps({"name": "Warm sunset"}))
open("/tmp/Invoice.pdf", "wb").write(b"%PDF-1.4 not really")
PY
make_test_png /tmp/Holiday.png
adb shell mkdir -p "$S"
for f in "Dino walk.joybrush" "Neon nights.joypack" "Neon sign.vis.json" "Pink tube.text.json" "Warm sunset.grade.json" "Invoice.pdf" "Holiday.png"; do
    adb push "/tmp/$f" "$S/$f" >/dev/null
done
adb shell chmod -R a+rwx "$S"

adb shell mkdir -p $F
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

# share_one <file> <mime> <shot name>: another app sharing that file at Joy Creator
share_one() {
    adb shell am force-stop "$PKG"; settle 2
    adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" -a android.intent.action.SEND -t "$2" \
        --eu android.intent.extra.STREAM "file://$S/$(echo "$1" | sed 's/ /%20/g')" >/dev/null
    settle 8
    shot "$3"; list "$3" 24
    adb logcat -d | grep -E "FATAL|AndroidRuntime|ShareIn" | head -6
}

# a room that closed again says why
how_it_went() { adb logcat -d -b main,system,crash | grep -aE "FATAL|AndroidRuntime|DEBUG   |has died|Force finishing|START u0|Displayed|VisLab|TextLab" | tail -45 | cut -c1-240; }

# room_open <activity>: the button opened that room
room_open() {
    local front; front=$(adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity")
    case "$front" in *"$1"*) echo "PASS its button opens $1" ;; *) echo "FAIL its button opens $1: $front" ;; esac
}

echo "######## 1: a Joy Brush drawing"
share_one "Dino walk.joybrush" application/octet-stream sharein_drawing
echo "== top of the folder:"; adb shell "ls -p $F"
tap_text "Open in JoyBrush" >/dev/null 2>&1; settle 8; shot sharein_drawing_opened
room_open JoyBrushActivity

echo "######## 2: a VisLab look"
share_one "Neon sign.vis.json" application/json sharein_vislab
echo "== Supplies/Looks:"; adb shell "ls $F/Supplies/Looks"
tap_text "Open in MusicScape" >/dev/null 2>&1; settle 8; shot sharein_vislab_opened
how_it_went
room_open VisLabActivity

echo "######## 3: a TextLab look"
share_one "Pink tube.text.json" application/json sharein_textlab
tap_text "Open in TitleScreen" >/dev/null 2>&1; settle 8; shot sharein_textlab_opened
how_it_went
room_open TextLabActivity

echo "######## 4: a colour grade look (no room of its own)"
share_one "Warm sunset.grade.json" application/octet-stream sharein_grade
echo "== Supplies/Looks:"; adb shell "ls $F/Supplies/Looks"

echo "######## 5: the same drawing again (already in the folder)"
share_one "Dino walk.joybrush" application/octet-stream sharein_drawing_again
echo "== top of the folder:"; adb shell "ls -p $F"

echo "######## 6: a .joypack goes to the pack screen"
share_one "Neon nights.joypack" application/zip sharein_pack
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"

echo "######## 7: a PDF is refused in plain words"
share_one "Invoice.pdf" application/pdf sharein_pdf

echo "######## 8: a picture, as before"
share_one "Holiday.png" image/png sharein_picture
echo "== top of the folder:"; adb shell "ls -p $F"

echo "######## the Library lists the drawing and the looks"
adb shell am force-stop "$PKG"; settle 2
launch_app; settle 10
tap_text "Open the library" >/dev/null 2>&1; settle 5; shot library_after; list library_after 40
echo "######## asked for, Joybot opens a look and steps aside"
W=/tmp/pretend; rm -rf "$W"; mkdir -p "$W"
echo '[{"calls": [{"name": "open_library_item", "args": {"item": "Neon sign"}}]}, {"text": "There it is."}]' > "$W/turns.json"
python3 "$HERE_LIB/pretend_ai.py" 18190 "$W/turns.json" "$W" > "$W/log.txt" 2>&1 & AI=$!
adb reverse tcp:18190 tcp:18190 >/dev/null
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity --es room joybot-chat --es chat_room LOBBY --es ai_standin http://127.0.0.1:18190/v1 --es ask 'open the Neon sign look'" >/dev/null
settle 25; shot joybot_opens_look; ls "$W"
room_open VisLabActivity
kill $AI 2>/dev/null; adb reverse --remove tcp:18190 >/dev/null 2>&1
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
