# limit: 2400
# SH2-f: the six films Google Play asks for (fgs_films.py), made with the Play build. Named capture_* for the emulator's test camera.
# Run with:  tools/cloud-build.ps1 emulator <ref> capture_fgs_films phone33 "" playRelease
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
adb shell settings put system screen_off_timeout 1800000
adb shell cmd media_session volume --stream 3 --set 0 >/dev/null 2>&1
# a made-up video: slow colours and a soft chord; nobody's picture or voice
ffmpeg -loglevel error -y -f lavfi -i "gradients=size=1280x720:rate=30:speed=0.02:c0=0x1b2a6b:c1=0xff7a59:c2=0xffc46b:n=3" \
    -f lavfi -i "sine=frequency=220" -f lavfi -i "sine=frequency=330" -filter_complex "[1][2]amix=inputs=2,volume=0.4[a]" -map 0:v -map "[a]" \
    -t 40 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac /tmp/sky.mp4
adb shell mkdir -p /sdcard/Movies /sdcard/Documents/JoyCreatorTest
adb push /tmp/sky.mp4 "/sdcard/Movies/Evening sky.mp4" >/dev/null
adb shell "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Movies/Evening%20sky.mp4'" >/dev/null 2>&1
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
adb shell mkdir -p "/sdcard/Documents/JoyCreatorTest/Videos"; adb push /tmp/sky.mp4 "/sdcard/Documents/JoyCreatorTest/Videos/Evening sky.mp4" >/dev/null
python3 "$HERE_LIB/fgs_films.py"
