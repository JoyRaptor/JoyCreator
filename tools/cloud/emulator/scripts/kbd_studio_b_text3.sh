# Row 41 sideways (middle and low title), and upright with the timeline dragged as low as it goes.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_project kbd-b-text-mid
turned
dtap 1110 214; settle 5; note_kbd row041_mid_side
adb shell input text SIDE; settle 5; note_kbd row041_mid_side_typed
close_kbd
rot 0
open_project kbd-b-text-low
turned
see low_side_closed
dtap 1110 395; settle 5; note_kbd row041_low_side
adb shell input text SIDE; settle 5; note_kbd row041_low_side_typed
close_kbd
rot 0
# the user drags the bar down so the picture is as tall as it can be
open_project kbd-b-text-low
dump
gy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "timeline_grab_bar" | awk '{print $2}')
swipe 540 "${gy:-1593}" 540 2000 900; settle 4
see tall_closed
dump
gy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "timeline_grab_bar" | awk '{print $2}')
echo "grab bar now at y=$gy"
dtap 540 $(( 190 + (${gy:-1593} - 28 - 190) * 92 / 100 )); settle 5; note_kbd row041_low_tall_up
adb shell input text QQ; settle 5; note_kbd row041_low_tall_up_typed
finish_script
