# limit: 1800
# The Play build installed over an older one, with work made in the older one (play_walk.py).
# Run with:  EMU_OLD_RUN=<an earlier playRelease run> tools/cloud-build.ps1 emulator <ref> play_update phone33 "" playRelease
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/play_walk.py" update
