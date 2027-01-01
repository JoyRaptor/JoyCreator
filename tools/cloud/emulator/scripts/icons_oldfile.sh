# limit: 900
# FR1-appicons: a settings file that names an icon the app no longer has, used in this build (play_walk.py).
# Run with:  tools/cloud-build.ps1 emulator <ref> icons_oldfile phone "" playRelease
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/play_walk.py" oldfile
