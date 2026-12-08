# ANI-1 lone Dangle (12-05 Note 9 bug): one ordinary Pin in the middle of the picture, one Dangle pin to its right with
# no bone. Before the 12-06 fix the whole picture turned about 90 degrees at 0:00; after it, nothing moves until the
# middle pin moves. The harness picture's colours run red left-to-right and green top-to-bottom, so a turn shows as
# the gradient changing direction. Shots: before_dangle, dangle_placed, closed_at_zero, playing_1, playing_2.
. "$HERE_LIB/lib_app.sh"
seed_picture_project || { echo "seed failed"; exit 1; }
shot picture_only
hold 540 880 1100; settle 3
tap 718 39   # the drawer's person-icon tab is the Puppet tab (custom drawn, no text node)
settle 3
shot puppet_open
tap_text "Pin tool" >/dev/null 2>&1; settle 1
tap 540 1000; settle 3
shot before_dangle
dump before_dangle
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "Dangle tool" >/dev/null 2>&1 || echo "no Dangle tool needle"
settle 1
tap 720 1000; settle 4
shot dangle_placed
dump dangle_placed
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
key KEYCODE_BACK; settle 3
shot closed_at_zero
tap 542 1672; settle 2
shot playing_1
settle 2
shot playing_2
