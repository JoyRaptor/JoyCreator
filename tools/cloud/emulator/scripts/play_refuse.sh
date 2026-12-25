# limit: 2700
# A stranger installs the Play build and refuses every permission it asks for (play_walk.py). Named in the Play walk of SHOW-1.
# Run with:  tools/cloud-build.ps1 emulator <ref> play_refuse phone33 "" playRelease
. "$HERE_LIB/lib_app.sh"
adb uninstall "$PKG" >/dev/null 2>&1
adb install -r apk/app-debug.apk || exit 1          # without -g: nothing is granted, as from Google Play
python3 "$HERE_LIB/play_walk.py" refuse
