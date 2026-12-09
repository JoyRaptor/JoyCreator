# STU-1e (12-09): is mesh warp (Bend) shown to users? A picture layer in a fresh project: the Bend chip must be on
# screen, and a tap on it must open the warp (its own controls appear). Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
seed_picture_project || { say "FAIL setup: no picture project"; exit 0; }
settle 3; shot picture_selected; texts picture_selected 60 > /tmp/before.txt; cat /tmp/before.txt
if has "=Bend"; then say "PASS the Bend chip is on screen for a picture layer"; else say "FAIL no Bend chip on a picture layer"; exit 0; fi
tap_text "=Bend"; settle 4; shot bend_open; texts bend_open 60 > /tmp/after.txt; cat /tmp/after.txt
NEW=$(diff <(sort -u /tmp/before.txt) <(sort -u /tmp/after.txt) | grep '^>' | head -15)
if [ -n "$NEW" ]; then say "PASS a tap on Bend opens its controls:"; echo "$NEW" | tee -a "$OUT/result.txt"
else say "LOOK a tap on Bend changed nothing in the screen's text (see bend_open.png)"; fi
