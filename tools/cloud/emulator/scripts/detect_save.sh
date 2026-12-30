# limit: 1500
# Detect: saving, sharing and deleting really done, not only compiled. The classic gallery saves through SaveFiles since
# 12-29; our wall did already. A picture saved from each must be a file in Downloads/Joy Creator with the size of the one
# it came from; a picture's share opens the system's sheet; one deleted in the classic gallery is in the Trash and comes
# back from there; and the wall's pull handle is taken once and dragged. CHECK lines stand on files, the store and the
# app's own notice, not on a tap having landed. The sixteen moments are detect_choice.sh's.
DETECT_SEED_ONLY=1
. "$HERE_LIB/scripts/detect_choice.sh"

DL="/sdcard/Download/Joy Creator"
OLDPLACE="/sdcard/Download/FadCam"
sql() { adb shell "sqlite3 $DB \"$1\"" 2>&1 | tr -d '\r'; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
saved_list() { adb shell "ls -1 '$DL' 2>/dev/null" | tr -d '\r' | sort; }
size_on_phone() { adb shell "stat -c %s '$1' 2>/dev/null" | tr -d '\r'; }
top_window() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
notices() { adb shell dumpsys notification --noredact 2>/dev/null | grep -c "saved in Downloads/Joy Creator"; }
said() { if [ "$2" = yes ]; then echo "CHECK $1: PASS ($3)"; else echo "CHECK $1: FAIL ($3)"; fi; }
# long_press_card: on a picture, then on its caption, until selecting has begun (the node named in $1 is there)
long_press_card() {
    local needle xy
    for needle in image_gallery_snapshot text_gallery_title; do
        dump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$needle" 0 | head -1)
        [ -n "$xy" ] || continue
        hold $xy 1300; settle 2
        echo "held '$needle' at $xy"
        dump; has "$1" && return 0                  # looked at again: a second long press would unselect it
    done
    return 1
}
# new_file <listing before>: the one name in Downloads/Joy Creator that was not there before, waited for
new_file() {
    local i now
    for i in $(seq 1 15); do
        now=$(comm -13 <(printf '%s\n' "$1") <(saved_list) | grep -v '^$' | head -1)
        [ -n "$now" ] && { echo "$now"; return 0; }
        sleep 2
    done
    return 1
}
# same_as_seed <saved name>: yes when the saved file is as long as the drawn picture it is named after ("p3 (2).png" is p3.png)
same_as_seed() {
    local from; from=$(echo "$1" | sed 's/ ([0-9]*)//')
    [ -s "$W/$from" ] && [ "$(size_on_phone "$DL/$1")" = "$(stat -c %s "$W/$from")" ] && echo yes
}

adb shell "rm -rf '$DL' '$OLDPLACE'"
launch_app; settle 8
detect 8
ALL=$(sql "select count(*) from ai_event_snapshot")
echo "moments' pictures at the start: $ALL"

echo "--- 1. the classic gallery: save one"
adb logcat -c
BEFORE=$(saved_list)
if long_press_card "button_lab_close_selection"; then said "classic gallery: a long press begins selecting" yes "1 selected"; else said "classic gallery: a long press begins selecting" no "no selecting"; fi
shot classic_selecting
tap_text "fab_gallery_batch"; settle 3
shot classic_batch_sheet; texts classic_batch_sheet 30
tap_text "=Save"; settle 3                          # (was "Save to gallery" until the sheet spoke of pictures)
shot classic_save_sheet; texts classic_save_sheet 30
said "classic gallery: the save sheet names Downloads/Joy Creator" "$(has "Downloads/Joy Creator" && echo yes)" "old wording was Downloads/FadCam: $(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Downloads/FadCam") times now"
tap_text "Copy to Downloads"
shot classic_save_just_tapped                        # the "Added to the queue" message, if the picture is in time
settle 2; shot classic_save_a_moment_later            # the "1 file saved in" message
GOT=$(new_file "$BEFORE")
said "classic gallery: the saved picture is a file in Downloads/Joy Creator" "$([ -n "$GOT" ] && echo yes)" "'$GOT', all there: $(saved_list | tr '\n' ' ')"
said "classic gallery: the saved file is as long as its picture" "$(same_as_seed "$GOT")" "$(size_on_phone "$DL/$GOT") bytes saved, $(stat -c %s "$W/$(echo "$GOT" | sed 's/ ([0-9]*)//')" 2>/dev/null) drawn"
said "classic gallery: a copy leaves the picture in Detect" "$([ -n "$GOT" ] && [ -n "$(size_on_phone "$SEED/$GOT")" ] && [ "$(sql "select count(*) from ai_event_snapshot")" = "$ALL" ] && echo yes)" "$(sql "select count(*) from ai_event_snapshot") of $ALL listed"
said "classic gallery: nothing went to the old place, Downloads/FadCam" "$([ -z "$(adb shell "ls -1 '$OLDPLACE' 2>/dev/null" | tr -d '\r')" ] && echo yes)" "$(adb shell "ls -1 '$OLDPLACE' 2>/dev/null" | tr -d '\r' | tr '\n' ' ')"
settle 3
said "classic gallery: the app said it was saved (its notice)" "$([ "$(notices)" != 0 ] && echo yes)" "$(notices) notice lines; log: $(adb logcat -d | grep -m1 -o 'saved [0-9]* of [0-9]*')"
adb shell cmd statusbar expand-notifications >/dev/null 2>&1; settle 2; shot classic_saved_notice; adb shell cmd statusbar collapse >/dev/null 2>&1; settle 1
tap_text "button_lab_close_selection"; settle 2

echo "--- 2. a picture's share opens the system's sheet (neither the gallery nor the wall has a share button of its own)"
detect 6
tap_text "text_gallery_title"; settle 4
shot picture_open; texts picture_open 30
tap_text "look_share" || tap_text "Share"; settle 5
shot share_sheet; texts share_sheet 20
TOP=$(top_window)
said "a picture's share opens the system's share sheet" "$(echo "$TOP" | grep -q -i -E "chooser|resolver" && echo yes)" "$TOP"
key 4; settle 2; key 4; settle 2
detect 6

echo "--- 3. the classic gallery: delete one, find it in the Trash, bring it back"
if long_press_card "button_lab_close_selection"; then :; else echo "no selecting before the delete"; fi
tap_text "fab_gallery_batch"; settle 3
tap_text "=Delete"; settle 3
shot classic_delete_ask; texts classic_delete_ask 20
tap_text "=Delete"; settle 6
shot classic_deleted
LEFT=$(sql "select count(*) from ai_event_snapshot")
said "classic delete: the picture left Detect" "$([ "$LEFT" = "$((ALL - 1))" ] && echo yes)" "$LEFT of $ALL listed"
GONE=""
for i in $(seq 1 16); do [ -z "$(size_on_phone "$SEED/p$i.png")" ] && { GONE="p$i.png"; break; }; done
INTRASH=$(adb shell "find /sdcard/Android/data/$PKG /data/data/$PKG -ipath '*trash*' -name '*${GONE:-nothing}*' 2>/dev/null" | tr -d '\r' | head -1)
said "classic delete: it is in the Trash" "$([ -n "$GONE" ] && [ -n "$INTRASH" ] && echo yes)" "'$GONE' left its place; in the Trash as: $INTRASH"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay trash >/dev/null; settle 7
shot trash; texts trash 30
# The Trash never comes to rest for uiautomator (run 52650443814: every dump there was the one before it), so its card and
# its Restore are pressed by place: the first card is at the top left, Restore the last pill of the dock, 31 dp above the foot.
DENS=$(adb shell wm density | tr -d '\r' | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
FOOT=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try: print(max(int(re.findall(r"\d+", n.get("bounds", "0 0 0 0"))[3]) for n in ET.parse("/tmp/ui.xml").getroot().iter("node")))
except Exception: print("")
PY
)
echo "the app's foot: $FOOT, density $DENS"
hold $((WIDE / 8)) 340 1300; settle 3
shot trash_chosen
tap $((WIDE - 130)) $((${FOOT:-$HIGH} - 31 * ${DENS:-320} / 160)); settle 4
shot trash_restore_asked
adb shell rm -f /sdcard/ui.xml                      # so that an old dump cannot be taken for this sheet
texts trash_restore_asked 20
if tap_text "Internal Storage"; then echo "chose 'Internal Storage': Detect's pictures go back into Detect from there"; else echo "the sheet's rows could not be read"; fi
settle 6; shot trash_after_restore
said "brought back from the Trash: the picture is a file where it was" "$([ -n "$GONE" ] && [ -n "$(size_on_phone "$SEED/$GONE")" ] && echo yes)" "$(size_on_phone "$SEED/$GONE") bytes at its place; elsewhere: $(saved_list | tr '\n' ' ')"
key 4; settle 2
adb shell am force-stop "$PKG"; settle 1; launch_app; settle 9; detect 15
shot classic_after_restore
echo "NOTE in Detect again after the restore: $(sql "select count(*) from ai_event_snapshot") of $ALL (the drawn pictures do not carry a real picture's name, so the app may not know one again by its name)"

echo "--- 4. our wall: save one from its bar"
menu; row "detect_choice_wall"; settle 4
BEFORE=$(saved_list)
N0=$(notices)
if long_press_card "detect_wall_save"; then said "our wall: a long press begins selecting" yes "bar shown"; else said "our wall: a long press begins selecting" no "no bar"; fi
shot wall_selecting; texts wall_selecting 30
tap_text "detect_wall_save"; settle 3
shot wall_save_sheet; texts wall_save_sheet 20
said "our wall: the save sheet names Downloads/Joy Creator" "$(has "Downloads/Joy Creator" && echo yes)" ""
tap_text "Copy to Downloads"
shot wall_save_just_tapped
settle 2; shot wall_save_a_moment_later
GOT=$(new_file "$BEFORE")
said "our wall: the saved picture is a file in Downloads/Joy Creator" "$([ -n "$GOT" ] && echo yes)" "'$GOT', all there: $(saved_list | tr '\n' ' ')"
said "our wall: the saved file is as long as its picture" "$(same_as_seed "$GOT")" "$(size_on_phone "$DL/$GOT") bytes saved"
settle 3
said "our wall: the app said it was saved (its notice)" "$([ "$(notices)" != 0 ] && echo yes)" "$(notices) notice lines, $N0 before"
shut; detect 6

echo "--- 5. the wall's pull handle, taken once"
menu; row "=1"; settle 2; shut; settle 2            # one picture across: a long wall on a tablet too
detect 6
for k in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do swipe $((WIDE / 2)) $((HIGH * 4 / 5)) $((WIDE / 2)) $((HIGH / 5)) 120; done
settle 3
texts wall_end 12
BOX=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
best = None
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if not re.search("RecyclerView|GridView|ListView", n.get("class", "")): continue      # a grid's list tells itself as GridView
    b = list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
    if len(b) == 4 and (best is None or (b[3] - b[1]) * (b[2] - b[0]) > (best[3] - best[1]) * (best[2] - best[0])):
        best = b
        low = [int(re.findall(r"\d+", c.get("bounds", "0 0 0 0"))[3]) for c in n]      # where its last card ends
        last = max([y for y in low if y < b[3]] or [b[3]])
print(*best, last) if best else print("")
PY
)
echo "the wall's list: $BOX"
DENS=$(adb shell wm density | tr -d '\r' | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
set -- $BOX
if [ -n "${5:-}" ] && [ -n "$DENS" ]; then
    # At the end of the wall the handle's foot is where the last card ends: the list keeps 96 dp and the height of the
    # app's bar free below it (run 52657853707 took it 96 dp above the list's own foot, which was under the handle).
    # NOT PROVEN YET: run 52660187235 pressed the right place on the tablet and the handle was still not taken; its
    # picture shows the handle standing, not held. Two `input`s cannot be timed to 1.4 s here. A hand on a real phone
    # settles it.
    HX=$(($3 - 10)); HY=$(($5 - 24 * DENS / 160))
    # a short stroke down brings the handle out; the next finger takes it and drags it up, slowly, so it can be photographed held
    # The handle stays 1.4 s after the wall last moved, and an `input` takes about a second to begin: both are started
    # together, the second 0.9 s behind, so its finger comes down shortly after the first has lifted (run 52650443814: one
    # after the other came too late, the handle had gone).
    adb shell "input swipe $((WIDE / 2)) $((HIGH / 2)) $((WIDE / 2)) $((HIGH / 2 + 140)) 300 & sleep 0.9; input swipe $HX $HY $HX $(($2 + ($4 - $2) / 3)) 5000; wait" &
    sleep 4
    shot wall_handle_held
    wait
    settle 1; shot wall_handle_let_go
    texts wall_after_handle 12
    cmp -s "$OUT/ui_wall_end.xml" "$OUT/ui_wall_after_handle.xml" && SAME=yes || SAME=no
    has "detect_wall_save" && SAME="selecting began instead"
    said "the wall's pull handle, dragged up from the end, moved the wall towards its beginning" "$([ "$SAME" = no ] && echo yes)" "unchanged: $SAME; handle taken at $HX,$HY; a finger dragged up on the pictures themselves would have left the end where it was"
else
    said "the wall's pull handle, dragged up from the end, moved the wall towards its beginning" no "the list was not found: '$BOX', density '$DENS'"
fi
menu; row "=2"; settle 1; shut
menu; row "detect_choice_wall"; settle 3            # the classic gallery opens again, as before this walk
echo "script done"
