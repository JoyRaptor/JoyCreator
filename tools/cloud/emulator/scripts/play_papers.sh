# SH1-c: the Play build installed from its bundle's pieces has the extras pack beside it, and JoyBrush's papers work from there.
# Run with:  tools/cloud-build.ps1 emulator <ref> play_papers phone "" playBundle
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
through_intro
bad=0
P=$(adb shell pm path "$PKG" | tr -d '\r'); echo "$P"
echo "$P" | grep -q joyassets && echo "PASS the extras pack is installed with the app" || { echo "FAIL no extras pack beside the app"; bad=1; }
# with no network at all: the pack is on the phone, nothing is fetched
adb shell svc wifi disable; adb shell svc data disable
python3 "$HERE_LIB/play_papers.py" || bad=1
exit $bad
