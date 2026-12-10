# REB-TRASH: the rewritten TrashManager on a device, against a Trash written the way the old (FadCam) code wrote it.
# Seeds the app's Trash folder and trash_metadata.json by hand (run-as, so the files are the app's own), then:
#   1. Recently deleted lists the items it should (a 2-day and a 1-day old recording);
#   2. the 40-day-old one is auto-emptied by the default 30-day rule (file and row), the younger ones untouched;
#   3. Restore > Downloads Folder puts old_rec.mp4 back in Downloads/Joy Creator with its bytes, and its row goes.
# Results: $OUT/result.txt (PASS / FAIL / LOOK lines).
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
# Cards show the name without its extension (run 48621882683: "old_rec", "13 B", "28 days left").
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
asapp sh -c "'printf OLDTRASHBYTES > $EXT/Trash/VideoRecordings/old_rec.mp4'"
asapp sh -c "'printf KEEPBYTES > $EXT/Trash/VideoRecordings/keep_rec.mp4'"
asapp sh -c "'printf STALE > $EXT/Trash/stale_rec.mp4'"          # an old item at the Trash's root, from before kind folders
LIST="[{\"originalUriString\":\"file://$EXT/FadCam/old_rec.mp4\",\"originalDisplayName\":\"old_rec.mp4\",\"trashFileName\":\"VideoRecordings/old_rec.mp4\",\"dateTrashed\":$((NOW - 2*DAY)),\"isFromSaf\":false,\"sizeBytes\":13},"
LIST="$LIST{\"originalUriString\":\"file://$EXT/FadCam/keep_rec.mp4\",\"originalDisplayName\":\"keep_rec.mp4\",\"trashFileName\":\"VideoRecordings/keep_rec.mp4\",\"dateTrashed\":$((NOW - DAY)),\"isFromSaf\":false,\"sizeBytes\":9},"
LIST="$LIST{\"originalUriString\":\"file:///sdcard/FadCam/stale_rec.mp4\",\"originalDisplayName\":\"stale_rec.mp4\",\"trashFileName\":\"stale_rec.mp4\",\"dateTrashed\":$((NOW - 40*DAY)),\"isFromSaf\":false}]"
B64=$(printf '%s' "$LIST" | base64 | tr -d '\n')      # adb shell does not pass stdin through to run-as; base64 has no quotes to mangle
asapp mkdir -p files
asapp sh -c "'echo $B64 | base64 -d > files/trash_metadata.json'"     # quoted twice: adb shell re-parses its joined arguments
SEEDED=$(asapp cat files/trash_metadata.json | tr -d '\r')
case "$SEEDED" in *old_rec*keep_rec*stale_rec*) say "seeded the old-format list (3 rows)";; *) say "FAIL setup: the list did not seed: '$(echo "$SEEDED" | head -c 80)'"; exit 0;; esac
asapp ls -R "$EXT/Trash" | tr -d '\r' | tee -a "$OUT/result.txt"

# ── 1 + 2: Recently deleted ──
launch_app; settle 8
# the overlay intent left the lobby showing (run 48597746332): go the way a person does, as trash_close.sh does
main_start --es open_overlay library; settle 6
tap_text "Sort, view and more" >/dev/null 2>&1; settle 3
tap_text "=Trash" >/dev/null 2>&1 || tap_text "Recently deleted" >/dev/null 2>&1; settle 6
shot trash_open; texts trash_open 60 > "$OUT/trash_open.txt"
if has "old_rec"; then say "PASS a 2-day-old recording from the old Trash lists"; else say "FAIL old_rec.mp4 not listed"; fi
if has "keep_rec"; then say "PASS a 1-day-old recording from the old Trash lists"; else say "FAIL keep_rec.mp4 not listed"; fi
if has "stale_rec"; then say "FAIL the 40-day-old item still lists (30-day rule)"; else say "PASS the 40-day-old item is not listed"; fi
L=$(asapp cat files/trash_metadata.json | tr -d '\r')
case "$L" in *stale_rec*) say "FAIL stale_rec still in trash_metadata.json";; *) say "PASS stale_rec gone from trash_metadata.json";; esac
case "$L" in *old_rec*keep_rec*|*keep_rec*old_rec*) say "PASS the two younger rows kept";; *) say "FAIL a younger row was lost: $L";; esac
if asapp ls "$EXT/Trash/stale_rec.mp4" >/dev/null 2>&1; then say "FAIL stale_rec.mp4 file still in the Trash folder"; else say "PASS stale_rec.mp4 file deleted"; fi
if asapp ls "$EXT/Trash/VideoRecordings/keep_rec.mp4" >/dev/null 2>&1; then say "PASS keep_rec.mp4 file untouched"; else say "FAIL keep_rec.mp4 file gone"; fi

# ── 3: restore old_rec.mp4 to Downloads ──
dump; XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "old_rec" 0 | head -1)
if [ -z "$XY" ]; then say "FAIL no old_rec.mp4 card to hold"; exit 0; fi
hold $XY 1200; settle 3; shot chosen
tap_text "Restore" >/dev/null 2>&1 || tap_text "restore" >/dev/null 2>&1 || say "LOOK no Restore button by name"
settle 3; shot restore_sheet; texts restore_sheet 40 > "$OUT/restore_sheet.txt"
tap_text "Downloads Folder" >/dev/null 2>&1 || say "LOOK no Downloads Folder row"
settle 6; shot after_restore
say "Downloads now: $(adb shell "ls -R '/sdcard/Download'" 2>/dev/null | tr -d '\r' | tr '\n' ' ' | head -c 300)"
GOT=$(adb shell "cat '/sdcard/Download/Joy Creator/old_rec.mp4'" 2>/dev/null | tr -d '\r')   # quoted twice: adb shell splits on the space
if [ "$GOT" = "OLDTRASHBYTES" ]; then say "PASS old_rec.mp4 restored to Downloads/Joy Creator with its bytes"; else say "FAIL restored file missing or changed: '$GOT'"; fi
L=$(asapp cat files/trash_metadata.json | tr -d '\r')
case "$L" in *old_rec*) say "FAIL old_rec row still in the list after restore";; *) say "PASS old_rec row gone after restore";; esac
case "$L" in *keep_rec*) say "PASS keep_rec row still there";; *) say "FAIL keep_rec row lost by the restore";; esac
if asapp ls "$EXT/Trash/VideoRecordings/old_rec.mp4" >/dev/null 2>&1; then say "FAIL old_rec.mp4 still in the Trash folder"; else say "PASS old_rec.mp4 left the Trash folder"; fi
if asapp ls files/trash_metadata.json.bak >/dev/null 2>&1; then say "PASS the list keeps a backup beside it"; else say "LOOK no trash_metadata.json.bak"; fi
if has "keep_rec"; then say "PASS keep_rec.mp4 still listed after the restore"; else say "FAIL keep_rec.mp4 no longer listed"; fi
