# limit: 1800
# The Play build on a phone with no internet from its first start (play_walk.py).
# Run with:  tools/cloud-build.ps1 emulator <ref> play_offline phone33 "" playRelease
. "$HERE_LIB/lib_app.sh"
adb uninstall "$PKG" >/dev/null 2>&1; adb install -r -g apk/app-debug.apk || exit 1
adb shell mkdir -p /sdcard/Movies; adb push "$HERE_LIB/assets/sh1b/TEST_speech.mp4" /sdcard/Movies/TEST_speech.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Movies/TEST_speech.mp4" >/dev/null 2>&1
python3 "$HERE_LIB/play_walk.py" offline
