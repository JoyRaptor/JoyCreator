# VOX-3f: the Rendering animation on Studio's real export screen. Seeds a picture project (as studio_back_export.sh
# does), switches the emulator's animations on, starts an export and takes a burst of pictures while it runs, then
# one of the finished screen (the tick stands where the animation was). The animation setting is put back at the end.
. "$HERE_LIB/lib_app.sh"
ORIG_SCALE=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')
restore_scale() { adb shell settings put global animator_duration_scale "${ORIG_SCALE:-0}"; }
trap restore_scale EXIT
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot start
tap_text "Export" || tap 953 47
settle 3; shot export_sheet; listing export_sheet 50
adb shell settings put global animator_duration_scale 1
adb logcat -c
tap_text "=Export" || tap_text "Export video" || tap_text "Start export"
for i in 1 2 3 4 5 6 7 8; do shot "exporting_$i"; sleep 0.4; done
for i in $(seq 1 40); do
    adb shell settings put global animator_duration_scale 0     # a dump needs a still screen
    dump; n=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Done")
    [ "$n" != "0" ] && break
    adb shell settings put global animator_duration_scale 1
    shot "exporting_later_$i"
    sleep 3
done
restore_scale
settle 2; shot export_done; listing export_done 30
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in" | tail -30
echo "script done"
