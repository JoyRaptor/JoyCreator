# limit: 1500
# FR1-appicons: an older debug build that passes for Notes, with a button on the home screen, updated to this one (play_walk.py).
# Run with:  EMU_OLD_RUN=<an emulator run of a commit from before it> tools/cloud-build.ps1 emulator <ref> icons_update phone
. "$HERE_LIB/lib_app.sh"
python3 "$HERE_LIB/play_walk.py" icons
