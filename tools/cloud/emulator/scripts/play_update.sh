# limit: 1800
# The Play build installed over an older one, with work made in the older one (play_walk.py).
# Run with:  EMU_OLD_RUN=<an earlier playRelease run> tools/cloud-build.ps1 emulator <ref> play_update phone33 "" playRelease
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Movies; adb push "$HERE_LIB/assets/sh1b/TEST_speech.mp4" /sdcard/Movies/TEST_speech.mp4 >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Movies/TEST_speech.mp4" >/dev/null 2>&1
python3 "$HERE_LIB/play_walk.py" update
