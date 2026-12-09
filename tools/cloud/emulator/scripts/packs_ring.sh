# W1-P092 + W1-P091: the pack manager (what each pack holds, a tiny cover, Update from a file, the empty state) and the Capture
# home's round storage gauge (normal, then with the disk nearly full). Sourced by run.sh (cwd = the repo).
. "$HERE_LIB/lib_app.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
say() { dump "$1"; echo "== $1: $(front)"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
main_start() { adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null 2>&1; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done

# two versions of one pack, with a cover picture
for v in 1.0 1.1; do
    rm -rf /tmp/pk && mkdir -p /tmp/pk/fonts /tmp/pk/looks
    make_test_png /tmp/pk/cover.png
    printf 'fontbytes' > /tmp/pk/fonts/One.ttf
    printf 'fontbytes' > /tmp/pk/fonts/Two.ttf
    printf '{}' > /tmp/pk/looks/Neon.textlook.json
    cat > /tmp/pk/joypack.json <<J
{"format":"joy.pack/1","id":"agent.ring-test","name":"Neon titles","author":"agent","version":"$v","about":"Glowing title looks and two fonts.","cover":"cover.png",
 "contents":[{"socket":"text-look","file":"looks/Neon.textlook.json"},{"socket":"font","file":"fonts/One.ttf"},{"socket":"font","file":"fonts/Two.ttf"}]}
J
    python3 -I tools/joypack/make_pack.py /tmp/pk /tmp/neon_$v.joypack
    adb push /tmp/neon_$v.joypack /sdcard/Download/neon_$v.joypack >/dev/null
done
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3

echo "== A. empty state: a folder, no packs yet"
choose_folder || echo "choose_folder stopped early"
main_start --es open_overlay library; settle 10
tap_text "Sort, view and more" || echo "no options button"; settle 3
shot library_options
tap_text "Joy packs" || echo "no Joy packs row"; settle 4
shot packs_empty
say packs_empty

echo "== B. one pack installed (version 1.0)"
key 4; settle 1; key 4; settle 1
adb shell am start -n "$PKG/cc.joycreator.textlab.PackOpenActivity" -a android.intent.action.VIEW -d file:///sdcard/Download/neon_1.0.joypack -t application/octet-stream >/dev/null
settle 7; shot pack_ask
tap_text "=Install" || tap_text "Install"; settle 6
main_start --es open_overlay library; settle 8
tap_text "Sort, view and more" >/dev/null 2>&1; settle 3
tap_text "Joy packs" || echo "no Joy packs row"; settle 5
shot packs_list
say packs_list 50

echo "== C. Update from a file (the system picker, then the update question)"
tap_text "Update from a file" || echo "no Update from a file row"; settle 5
shot update_picker
dump update_picker; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
tap_text "Show roots" >/dev/null 2>&1; settle 2
tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
tap_text "neon_1.1" || echo "picker did not show neon_1.1"; settle 6
shot update_question
say update_question 30

echo "== D. the Capture home's storage gauge, normal"
adb shell am force-stop "$PKG"; settle 2
main_start --ei navigate_to_tab 0; settle 9
for label in "Not now" "Allow" "While using the app" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
settle 3
shot capture_home
say capture_home 60
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "storage|space|free|percent|gauge" | head

echo "== E. the same with the disk nearly full (careful amber, then danger red)"
df /sdcard 2>/dev/null; adb shell df /sdcard /data | tail -3
read -r TOTAL AVAIL <<EOF
$(adb shell df -k /data | tail -1 | tr -d '\r' | awk '{print $2, $4}')
EOF
echo "total KB $TOTAL avail KB $AVAIL"
if [ -n "${TOTAL:-}" ] && [ -n "${AVAIL:-}" ]; then
    for pct in 30 8; do   # leave this percent free
        want=$(( TOTAL * pct / 100 ))
        have=$(adb shell df -k /data | tail -1 | tr -d '\r' | awk '{print $4}')
        fill=$(( have - want ))
        if [ "$fill" -gt 1024 ]; then
            adb shell "dd if=/dev/zero of=/data/local/tmp/fill_$pct bs=1048576 count=$(( fill / 1024 ))" >/dev/null 2>&1
        fi
        adb shell df -k /data | tail -1
        adb shell am force-stop "$PKG"; settle 2
        main_start --ei navigate_to_tab 0; settle 9
        for label in "Not now" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
        settle 3
        shot capture_free_${pct}
        dump capture_free_${pct}; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "storage|space|free|percent|%" | head
    done
    adb shell rm -f /data/local/tmp/fill_30 /data/local/tmp/fill_8
fi
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -20
echo "script done"
