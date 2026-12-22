# Export says why it cannot start: a clip whose file is gone opens the relink window, a full phone is called full.
# Then an empty project: undoing its only title brings the Add button back.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-missing '{"clips":[c("wide",2000,0),c("gone",2000,1),c("tall",2000,2)]}'
proj TEST-full '{"clips":[c("wide",4000)]}'
proj TEST-empty '{}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
open_studio TEST-missing; key 4; settle 2; in_studio || open_studio TEST-missing
see missing_open
tap_text btn_export >/dev/null 2>&1; settle 3
for i in 1 2 3; do has "Export Now" || break; tap_text "Export Now" >/dev/null 2>&1; [ $i = 1 ] && shot missing_at_once; settle 2; done   # a tap can be lost
see missing_after
has "Media Catalog" && r=1 || r=0; yes_no "a missing file: the relink window opens and stays" $r
calm "missing: export"
open_studio TEST-full; tap_text btn_export >/dev/null 2>&1; settle 3
FREE=$(adb shell df /data | tail -1 | awk '{print $4}')
adb shell "fallocate -l $(( (FREE - 6000) * 1024 )) /data/local/tmp/TEST_fill"; adb shell "dd if=/dev/zero of=/data/local/tmp/TEST_fill2 bs=4096" 2>&1 | tail -1; adb shell df /data | tail -1
tap_text "Export Now" >/dev/null 2>&1; settle 4; shot full_export; dump >/dev/null
# the screen's own dump may not fit on a full phone: free it first, the window stays
adb shell rm -f /data/local/tmp/TEST_fill /data/local/tmp/TEST_fill2; settle 2; see full_export_freed
has "no space left on this phone" && r=1 || r=0; yes_no "a full phone: the message says so" $r
calm "full: export"
open_studio TEST-empty; tap_text tool_text >/dev/null 2>&1; settle 4
for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
key 4; settle 2; tap 1033 38; settle 3   # keyboard away, then the drawer's x (its blinking cursor keeps the screen from being read)
adb shell rm -f /sdcard/ui.xml; see empty_title_closed
has "Enter text" && r=1 || r=0; yes_no "the title is there with its drawer closed" $r
adb shell rm -f /sdcard/ui.xml; tap_text btn_undo >/dev/null 2>&1; settle 3; adb shell rm -f /sdcard/ui.xml; see empty_undone
has "Add a video, picture or sound" && r=1 || r=0; yes_no "undoing the only title brings the Add button back" $r
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
