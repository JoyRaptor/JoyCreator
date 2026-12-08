# Row 41 more: sideways, a preview the user has made taller, and a brand new title from the Text tool.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
# taller preview: drag the grab bar down, then type into the low title
open_project kbd-b-text-low
swipe 540 1306 540 1800 800; settle 3
see low_tall_closed
xy=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "LOW WORDS" | head -1); echo "low words node: $xy"
# the words sit at 92% of the picture; find the picture's lower part from the grab bar
gy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "timeline_grab_bar" | awk '{print $2}')
echo "grab bar now at y=$gy"
ty=$(( 190 + (${gy:-1750} - 28 - 190) * 92 / 100 ))
dtap 540 $ty; settle 5; note_kbd row041_low_tall_up
adb shell input text QQ; settle 5; note_kbd row041_low_tall_up_typed
close_kbd
# new title from the Text tool
open_project kbd-b-main
tool tool_text; settle 3; note_kbd row041_new_up
adb shell input text NEWWORDS; settle 5; note_kbd row041_new_up_typed
close_kbd
# sideways (rotate with the editor on screen)
open_project kbd-b-text-mid
turned
see mid_side
finish_script
