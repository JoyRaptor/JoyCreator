# REB-TRASH screen gaps, on a device. Seeds two old-format Trash recordings (13 B + 9 B) by hand, as trash_store.sh does, then:
#   1. the hidden door (long-press on the Lobby logo) lands on Recently deleted;
#   2. the header shows the total size beside the count ("2 items · 22 B");
#   3. Options still offers "Classic trash" (kept until the Note 9 pass is on record and the owner has seen it);
#   4. a restore to Downloads works (file back with its bytes, its row gone) and Home hears ACTION_FILES_RESTORED.
# Results: $OUT/result.txt (PASS / FAIL / LOOK lines).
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
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done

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
asapp sh -c "'printf OLDTRASHBYTES > $EXT/Trash/VideoRecordings/old_rec.mp4'"
asapp sh -c "'printf KEEPBYTES > $EXT/Trash/VideoRecordings/keep_rec.mp4'"
LIST="[{\"originalUriString\":\"file://$EXT/FadCam/old_rec.mp4\",\"originalDisplayName\":\"old_rec.mp4\",\"trashFileName\":\"VideoRecordings/old_rec.mp4\",\"dateTrashed\":$((NOW - 2*DAY)),\"isFromSaf\":false,\"sizeBytes\":13},"
LIST="$LIST{\"originalUriString\":\"file://$EXT/FadCam/keep_rec.mp4\",\"originalDisplayName\":\"keep_rec.mp4\",\"trashFileName\":\"VideoRecordings/keep_rec.mp4\",\"dateTrashed\":$((NOW - DAY)),\"isFromSaf\":false,\"sizeBytes\":9}]"
B64=$(printf '%s' "$LIST" | base64 | tr -d '\n')
asapp mkdir -p files
asapp sh -c "'echo $B64 | base64 -d > files/trash_metadata.json'"
SEEDED=$(asapp cat files/trash_metadata.json | tr -d '\r')
case "$SEEDED" in *old_rec*keep_rec*) say "seeded the old-format list (2 rows, 22 bytes)";; *) say "FAIL setup: the list did not seed: '$(echo "$SEEDED" | head -c 80)'"; exit 0;; esac

# Capture (Home) once, so it is alive behind the Lobby when the restore broadcasts.
launch_app; settle 8
main_start --ei navigate_to_tab 0; settle 8
for label in "Not now" "Allow" "While using the app" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 2; done
shot capture
key 4; settle 3
adb logcat -c

# ── 1: the hidden door ──
shot lobby; texts lobby 30 > "$OUT/lobby.txt"
hold_text "lobby_banner" 1300 >/dev/null 2>&1
settle 4
if ! has "Recently deleted"; then
    # the chrome row sits over the banner; hold the upper-left corner where the wordmark is
    hold 150 160 1300; settle 4
fi
shot door_logo; texts door_logo 60 > "$OUT/door_logo.txt"
if has "=Recently deleted" || has "Close Recently deleted"; then say "PASS the Lobby logo hold opens Recently deleted"; else say "FAIL the Lobby logo hold did not open Recently deleted"; fi
if has "old_rec" && has "keep_rec"; then say "PASS both old-format recordings list"; else say "FAIL a seeded recording is not listed"; fi

# ── 2: the header (trash2_count; the screen draws it in capitals, run 48645624699: "2 ITEMS · 22 B") ──
count_line() { grep -m1 "trash2_count" "$1" | cut -d'|' -f1 | tr '[:lower:]' '[:upper:]' | sed 's/ *$//'; }
HEAD=$(count_line "$OUT/door_logo.txt")
case "$HEAD" in
    "2 ITEMS · 22 B"*) say "PASS the header shows the size beside the count: '$HEAD'";;
    *) say "FAIL the header has no size: '$HEAD'";;
esac

# ── 3: no classic door left ──
tap_text "Select, empty and more" >/dev/null 2>&1
settle 3; shot options; texts options 40 > "$OUT/options.txt"
if has "Delete for good after" || has "Use the old Trash code"; then
    if has "Classic trash"; then say "PASS Options keeps the Classic trash row (old screen selectable)"; else say "FAIL the Classic trash row is gone"; fi
else
    say "LOOK the Options sheet did not open (see options.txt)"
fi
key 4; settle 2
has "old_rec" || { say "LOOK back closed Recently deleted; reopening"; hold 150 160 1300; settle 5; }

# ── 4: restore old_rec.mp4 to Downloads ──
dump; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "old_rec" 0 | head -1)
if [ -z "$XY" ]; then say "FAIL no old_rec.mp4 card to hold"; exit 0; fi
hold $XY 1200; settle 3; shot chosen; texts chosen 60 > "$OUT/chosen.txt"
CH=$(count_line "$OUT/chosen.txt")
case "$CH" in "1 SELECTED · 13 B"*) say "PASS choosing sums only the chosen: '$CH'";; *) say "FAIL chosen header: '$CH'";; esac
tap_text "Restore" >/dev/null 2>&1 || tap_text "restore" >/dev/null 2>&1 || say "LOOK no Restore button by name"
settle 3; shot restore_sheet; texts restore_sheet 40 > "$OUT/restore_sheet.txt"
tap_text "Downloads Folder" >/dev/null 2>&1 || say "LOOK no Downloads Folder row"
settle 6; shot after_restore; texts after_restore 60 > "$OUT/after_restore.txt"
GOT=$(adb shell "cat '/sdcard/Download/Joy Creator/old_rec.mp4'" 2>/dev/null | tr -d '\r')
if [ "$GOT" = "OLDTRASHBYTES" ]; then say "PASS old_rec.mp4 restored to Downloads/Joy Creator with its bytes"; else say "FAIL restored file missing or changed: '$GOT'"; fi
L=$(asapp cat files/trash_metadata.json | tr -d '\r')
case "$L" in *old_rec*) say "FAIL old_rec row still in the list after restore";; *) say "PASS old_rec row gone after restore";; esac
case "$L" in *keep_rec*) say "PASS keep_rec row still there";; *) say "FAIL keep_rec row lost by the restore";; esac
AFTER=$(count_line "$OUT/after_restore.txt")
case "$AFTER" in "1 ITEM · 9 B"*) say "PASS the header follows the restore: '$AFTER'";; *) say "FAIL header after restore: '$AFTER'";; esac
if adb logcat -d | grep -q "Received ACTION_FILES_RESTORED. Refreshing stats."; then
    say "PASS Home heard the restore and refreshed its stats"
else
    say "LOOK no Home stats refresh in the log (Home may not have been alive)"
fi
if adb logcat -d | grep -q "FATAL EXCEPTION"; then say "FAIL a crash in the log"; adb logcat -d | grep -A12 "FATAL EXCEPTION" | tail -26 | tee -a "$OUT/result.txt"; else say "PASS no crash in the log"; fi
