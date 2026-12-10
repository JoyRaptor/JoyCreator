# STU-1e / STU-1q (12-09): is mesh warp (Bend) shown to users, and can a screen reader find it? A picture layer in a
# fresh project: the Bend pill must be in the screen's nodes (it is painted on the preview; STU-1q gave it a virtual
# node), a tap must turn it on (checked) and open the warp. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
bend_checked() { dump; grep -o '<node [^>]*content-desc="Bend"[^>]*>' /tmp/ui.xml | grep -o 'checked="[a-z]*"' | head -1; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
seed_picture_project || { say "FAIL setup: no picture project"; exit 0; }
settle 3; shot picture_selected; texts picture_selected 60 > /tmp/before.txt; cat /tmp/before.txt
if has "=Bend"; then
  say "PASS STU-1q the Bend pill is a node a screen reader can find ($(bend_checked))"
  [ "$(bend_checked)" = 'checked="false"' ] && say "PASS STU-1q it says it is off" || say "FAIL STU-1q it does not say it is off"
  tap_text "=Bend"
else
  say "FAIL STU-1q the Bend pill is not in the screen's nodes (screen reader cannot reach it)"
  tap 987 238
fi
settle 4; shot bend_open; texts bend_open 60 > /tmp/after.txt; cat /tmp/after.txt
[ "$(bend_checked)" = 'checked="true"' ] && say "PASS STU-1q after a tap it says it is on" || say "FAIL STU-1q after a tap it does not say it is on"
NEW=$(diff <(sort -u /tmp/before.txt) <(sort -u /tmp/after.txt) | grep '^>' | head -15)
if [ -n "$NEW" ]; then say "PASS a tap on Bend opens its controls:"; echo "$NEW" | tee -a "$OUT/result.txt"
else say "LOOK a tap on Bend changed nothing in the screen's text (see bend_open.png)"; fi
