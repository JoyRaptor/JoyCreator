# Another app hands over too much (12-23): a .joy that swells far past its own size is asked about and a no keeps nothing
# of it; one with no room for it is refused in plain words; 200 photos go straight in with the buttons still on the screen;
# 620 files get one question first. The last three are shared the way another app does (ACTION_SEND_MULTIPLE).
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
S=/sdcard/Android/media/share_test
R="$OUT/result.txt"
ok() { if [ "$1" = 0 ]; then echo "PASS $2" | tee -a "$R"; else echo "FAIL $2${3:+: $3}" | tee -a "$R"; fi; }
words() { dump "$1" >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > /tmp/words.txt; cat /tmp/words.txt | head -12; }
# waits up to <seconds> for those words
sees() { local i; for i in $(seq 1 "$1"); do words "$3" >/dev/null; grep -qi "$2" /tmp/words.txt && return 0; sleep 1; done; return 1; }
projects() { adb shell "run-as $PKG ls files/faditor/projects 2>/dev/null" | grep -c . ; }
incoming() { adb shell "run-as $PKG ls files/faditor/incoming 2>/dev/null" | grep -c . ; }
send_project() { adb shell am force-stop "$PKG"; settle 2; adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" \
    -a android.intent.action.SEND -t application/octet-stream --eu android.intent.extra.STREAM "file://$S/$1" >/dev/null; }

python3 - <<'PY'
import json, os, zipfile
page = json.dumps({"schemaVersion": 7, "id": "too-much-0001", "name": "Too much", "createdAt": 1, "lastModified": 1,
    "timeline": {"clips": [], "audioClips": [], "textOverlays": []}, "savedEmptyTimeline": True, "canvasPreset": "original"})
mb = b"\0" * (1 << 20)
with zipfile.ZipFile("/tmp/swells.joy", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("project.json", page)
    with z.open("media/nothing.bin", "w", force_zip64=True) as f:
        for _ in range(700): f.write(mb)
with zipfile.ZipFile("/tmp/plain.joy", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("project.json", page)
    z.writestr("media/a.bin", os.urandom(1 << 20))
with zipfile.ZipFile("/tmp/endless.joy", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("project.json", page)
    with z.open("media/nothing.bin", "w", force_zip64=True) as f:
        for _ in range(40 * 1024): f.write(mb)
os.makedirs("/tmp/photos", exist_ok=True)
for i in range(620):
    open("/tmp/photos/IMG_%04d.jpg" % i, "wb").write(b"\xff\xd8\xff\xe0" + os.urandom(3000) + b"\xff\xd9")
PY
ls -la /tmp/*.joy
adb shell mkdir -p "$S" "$F"
for f in swells plain endless; do adb push "/tmp/$f.joy" "$S/$f.joy" >/dev/null; done
adb push /tmp/photos "$S/" >/dev/null
adb shell chmod -R a+rwX "$S"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

N=$(projects)
send_project plain.joy; sees 40 "is in your projects" plain; ok $? "an ordinary project comes in unasked" "$(head -3 /tmp/words.txt)"; shot plain
[ "$(projects)" = $((N + 1)) ]; ok $? "and is one more project"

N=$(projects)
send_project swells.joy; sees 60 "This is a large project" swells; ok $? "a small file that swells is asked about" "$(head -3 /tmp/words.txt)"; shot swells_asks
tap_text "Don't bring it in" >/dev/null; settle 5
[ "$(projects)" = "$N" ] && [ "$(incoming)" = 0 ]; ok $? "no: nothing of it is kept" "$(projects) projects, $(incoming) half"
send_project swells.joy; sees 60 "This is a large project" swells2; tap_text "=Bring it in" >/dev/null
sees 90 "is in your projects" swells_in; ok $? "yes: it comes in" "$(head -3 /tmp/words.txt)"; shot swells_in

N=$(projects); FREE=$(adb shell df /data | tail -1 | awk '{print $4}')
send_project endless.joy; sees 60 "This is a large project" endless; tap_text "=Bring it in" >/dev/null
sees 400 "isn.t room for it" endless_no; ok $? "no room: said in plain words" "$(head -3 /tmp/words.txt)"; shot endless
settle 6; NOW=$(adb shell df /data | tail -1 | awk '{print $4}')
[ "$(projects)" = "$N" ] && [ "$(incoming)" = 0 ] && [ $((FREE - NOW)) -lt 200000 ]; ok $? "and the phone's room is back" "$FREE KB free before, $NOW after"

# send_photos <how many>
send_photos() {
    adb shell am force-stop "$PKG"; settle 2
    local list; list=$(python3 -c "print(','.join('file://$S/photos/IMG_%04d.jpg' % i for i in range($2, $2 + $1)))")
    echo "am start -n $PKG/com.fadcam.joyfolder.studio.ShareInActivity -a android.intent.action.SEND_MULTIPLE -t image/jpeg --eual android.intent.extra.STREAM $list" > /tmp/send.sh
    adb push /tmp/send.sh /data/local/tmp/send.sh >/dev/null; adb shell sh /data/local/tmp/send.sh | tail -1
}
send_photos 200 0; sees 240 "200 files saved" photos200; ok $? "200 photos: all saved, nothing asked" "$(head -3 /tmp/words.txt)"; shot photos200
grep -qi "and 194 more" /tmp/words.txt; ok $? "200 photos: a few named, the rest counted"
python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Done" | grep -q .; ok $? "200 photos: the buttons are on the screen"
send_photos 620 0; sees 60 "620 files at once" photos620; ok $? "620 files: one question first" "$(head -3 /tmp/words.txt)"; shot photos620
tap_text "Save all 620" >/dev/null; sees 400 "620 files saved" photos620_in; ok $? "620 files: yes saves them all" "$(head -3 /tmp/words.txt)"; shot photos620_in
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG"; [ $? != 0 ]; ok $? "no crash"
echo "script done: $(grep -c ^PASS "$R") passed, $(grep -c ^FAIL "$R") failed"
