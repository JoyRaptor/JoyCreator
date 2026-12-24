# FR2-d (12-23): the Library lists a film that came into the app's own recording folders by itself. The recordings index used to
# be read without a look at the disk, so on the Note 9 a take in the old folder's Camera/Back stayed unseen for twelve days.
# Steps: one film in files/FadCam/Camera/Back and the Library opened, so the index is filled; then a second film there and a
# third in files/Joy Creator/Camera/Back, the Library opened again; then the second taken away.
# VERDICT lines: first, old folder, new folder, gone, crash. Before the fix: old folder, new folder and gone fail.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
FILES="/sdcard/Android/data/$PKG/files"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
W=$(mktemp -d)
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=640x360:rate=24" -t 4 -c:v libx264 -preset ultrafast -pix_fmt yuv420p "$W/f.mp4"

put() { adb push "$W/f.mp4" "/data/local/tmp/f.mp4" >/dev/null; adb shell "mkdir -p '$1' && cp /data/local/tmp/f.mp4 '$1/$2.mp4' && ls -l '$1/$2.mp4'" | tr -d '\r' | sed 's/^/INFO put: /'; }
# look <word>: a fresh app, the Library with every kind on and the word searched; prints its last "shown N: names" line
look() {
    adb shell am force-stop "$PKG"; sleep 1; adb logcat -c
    adb shell am start -n "$DOOR" -e room library --ez all true -e q "$1" >/dev/null; settle 14
    adb logcat -d -s LibraryDoor:I | grep -o "shown [0-9]*:.*" | tail -1
}

through_intro
settle 2
put "$FILES/FadCam/Camera/Back" "zz first take"
got=$(look "zz first take"); echo "INFO first: $got"
case "$got" in *"zz first take"*) say "VERDICT PASS first: the index is filled" ;; "") say "VERDICT FAIL setup: the Library said nothing"; exit 0 ;; *) say "VERDICT FAIL first: $got" ;; esac

put "$FILES/FadCam/Camera/Back" "zz late take"
put "$FILES/Joy Creator/Camera/Back" "zz new take"
got=$(look "zz late take"); echo "INFO late: $got"; shot late
case "$got" in *"zz late take"*) say "VERDICT PASS old folder: a film that came by itself is listed" ;; *) say "VERDICT FAIL old folder: not listed ($got)" ;; esac
got=$(look "zz new take"); echo "INFO new: $got"
case "$got" in *"zz new take"*) say "VERDICT PASS new folder: a film that came by itself is listed" ;; *) say "VERDICT FAIL new folder: not listed ($got)" ;; esac

adb shell "rm '$FILES/FadCam/Camera/Back/zz first take.mp4'"
got=$(look "zz first take"); echo "INFO gone: $got"; shot gone
case "$got" in *"zz first take"*) say "VERDICT FAIL gone: a film that is no longer there is still listed" ;; "") say "VOID gone: the Library said nothing" ;; *) say "VERDICT PASS gone: a film taken away is no longer listed" ;; esac
if adb logcat -d -b crash | grep -q "$PKG"; then say "VERDICT FAIL crash"; else say "VERDICT PASS no crash"; fi
