# Studio marks: drop a bookmark from the ruler's time chip, see the floating marks chip, and where it sits.
. "$HERE_LIB/lib_app.sh"
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot marks_before
dump marks_before
box=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "editor_timeline_view" | head -1)
echo "timeline: $box"
read -r tl tt tr tb <<<"$(grep -o 'resource-id="[^"]*editor_timeline_view"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' /tmp/ui.xml | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')"
w=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f1)
echo "timeline bounds $tl $tt $tr $tb, screen width $w"
cx=$((w / 2))
# the time chip sits on the ruler under the playhead; its height inside the view depends on density, so walk down
for dy in 12 24 36 48 60 72 90; do
    tap "$cx" "$((${tt:-1200} + dy))"; settle 2
    dump marks_try
    if grep -q 'text="1 mark' /tmp/ui.xml; then echo "bookmark dropped at dy=$dy"; break; fi
done
shot marks_chip
dump marks_chip
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
# open the marks list from the chip, start a region, close the list by tapping outside, scrub, finish from the chip
tap_text "1 mark" && settle 3
shot marks_list
dump marks_list
tap_text "=Set In" || tap_text "Set In"; settle 2
shot marks_after_set_in
tap "$((w / 2))" 150; settle 2
shot marks_list_closed
swipe "$((w * 3 / 4))" "$((${tb:-1600} - 40))" "$((w / 4))" "$((${tb:-1600} - 40))" 400; settle 3
shot marks_scrubbed
dump marks_scrubbed
tap_text "End region here"; settle 3
shot marks_region_done
dump marks_region_done
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
