# Trash, 12-22: Restore on a recording whose file is already gone says so, offers to clear it, and counts only what came back.
# One alone, then two gone with one that is there. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
asapp() { adb shell run-as "$PKG" "$@"; }
main_start() {
    adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" 2>&1 | grep -q -i "error\|exception" \
        && adb shell su 0 am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null 2>&1
    return 0
}

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 2
adb shell am force-stop "$PKG"; settle 2

# ── the old Trash, as FadCam's TrashManager left it ──
EXT="/sdcard/Android/data/$PKG/files"
NOW=$(( $(adb shell date +%s | tr -d '\r') * 1000 ))
DAY=86400000
asapp mkdir -p "$EXT/Trash/VideoRecordings"
asapp sh -c "'printf KEEPBYTES > $EXT/Trash/VideoRecordings/keep_rec.mp4'"
row() { echo "{\"originalUriString\":\"file://$EXT/FadCam/$1.mp4\",\"originalDisplayName\":\"$1.mp4\",\"trashFileName\":\"VideoRecordings/$1.mp4\",\"dateTrashed\":$((NOW - $2*DAY)),\"isFromSaf\":false,\"sizeBytes\":9}"; }
LIST="[$(row lost_one 1),$(row lost_two 2),$(row lost_three 3),$(row keep_rec 4)]"      # only keep_rec has a file
B64=$(printf '%s' "$LIST" | base64 | tr -d '\n')
asapp mkdir -p files
asapp sh -c "'echo $B64 | base64 -d > files/trash_metadata.json'"
rows() { asapp cat files/trash_metadata.json | tr -d '\r' | grep -o '"trashFileName":"[^"]*"' | sed 's/.*\///; s/"//' | sort | tr '\n' ' '; }
echo "listed: $(rows)"
launch_app; settle 8
main_start --es open_overlay library; settle 6
tap_text "Sort, view and more" >/dev/null 2>&1; settle 3
tap_text "=Trash" >/dev/null 2>&1; settle 6; shot open; texts open 60
has "lost_one" || { say "FAIL 0 the Trash did not open"; exit 1; }

echo "######## 1: one, gone"
hold $(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "lost_one" 0 | head -1) 1200; settle 3
tap_text "Restore" >/dev/null 2>&1; settle 3; tap_text "Downloads Folder" >/dev/null 2>&1; settle 1; shot one_said; settle 2; shot one_asked; texts one_asked 60
has "Restored 1 item" && say "FAIL 1 it says it restored a file that is gone" || say "PASS 1 it does not claim to have restored it"
has "The file is gone" && say "PASS 1 it says the file is gone" || say "FAIL 1 it does not say the file is gone"
case "$(rows)" in *lost_one*) say "PASS 1 the entry waits for the person";; *) say "FAIL 1 the entry went without a word";; esac
tap_text "=Clear it" >/dev/null 2>&1; settle 2; shot one_cleared; settle 2
[ "$(rows)" = "keep_rec.mp4 lost_three.mp4 lost_two.mp4 " ] && say "PASS 1 Clear it takes only that entry" || say "FAIL 1 after clearing: $(rows)"

echo "######## 2: three, two of them gone"
tap_text "Select, empty and more" >/dev/null 2>&1; settle 3; tap_text "=Select all" >/dev/null 2>&1; settle 3; shot many_chosen
tap_text "Restore" >/dev/null 2>&1; settle 3; tap_text "Downloads Folder" >/dev/null 2>&1; settle 1; shot many_said; settle 2; shot many_asked; texts many_asked 60
has "2 files are gone" && say "PASS 2 it says two files are gone" || say "FAIL 2 it does not say two are gone"
has "Restored 1 item" && say "PASS 2 it says one came back" || say "FAIL 2 it does not say that one came back"
[ "$(adb shell "cat '/sdcard/Download/Joy Creator/keep_rec.mp4'" 2>/dev/null | tr -d '\r')" = KEEPBYTES ] && say "PASS 2 the one that was there is back, whole" || say "FAIL 2 keep_rec did not come back"
[ "$(rows)" = "lost_three.mp4 lost_two.mp4 " ] && say "PASS 2 the two gone ones are still listed" || say "FAIL 2 listed now: $(rows)"
tap_text "=Clear them" >/dev/null 2>&1; settle 2; shot many_cleared; settle 3; shot empty
[ -z "$(rows)" ] && say "PASS 2 Clear them empties the list" || say "FAIL 2 left: $(rows)"
[ "$(adb logcat -d -b crash | grep -c "Process: $PKG")" = 0 ] && say "PASS no crash" || say "FAIL the app closed"
echo "LOOK one_said / many_said: the words of the message"
! grep -q "^FAIL" "$OUT/result.txt"
