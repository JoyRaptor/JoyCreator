# The first ten seconds: short (tools/cloud/emulator/start_clock.py). The ways in only, on any profile. It wipes the app.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; sleep 3
through_intro
python3 "$HERE_LIB/start_clock.py" short
