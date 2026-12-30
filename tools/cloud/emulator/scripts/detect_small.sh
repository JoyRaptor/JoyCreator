# limit: 1500
# Detect, three small things after the classic screens stayed a choice (12-29):
#  1. A REAL moment (made by the app's own recorder, DetectHardProbe, so its file has a moment's name and place) is put to
#     the Trash from the classic gallery, brought back in the Trash screen, and must be LISTED in Detect again, in the
#     classic gallery and on the wall. detect_save.sh could only show the file coming back: its drawn pictures have no
#     moment's name, and Detect lists a restored picture again from its name (MomentRepair).
#  2. The classic gallery's save sheet speaks of pictures: no "gallery", no "videos".
#  3. "1 file saved in Downloads/Joy Creator" stands above the app's tabs, not on them (before: run 52650443814,
#     05_classic_save_a_moment_later.png and 19_wall_save_a_moment_later.png).
# Fifteen drawn moments are detect_choice.sh's; the sixteenth is the real one.
DETECT_SEED_ONLY=1
. "$HERE_LIB/scripts/detect_choice.sh"

SNAPS="/sdcard/Android/data/$PKG/files/FadCam/Forensics/Snapshots"
sql() { adb shell "sqlite3 $DB \"$1\"" 2>&1 | tr -d '\r'; }
texts() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
size_on_phone() { adb shell "stat -c %s '$1' 2>/dev/null" | tr -d '\r'; }
said() { if [ "$2" = yes ]; then echo "CHECK $1: PASS ($3)"; else echo "CHECK $1: FAIL ($3)"; fi; }
listed() { sql "select count(*) from ai_event_snapshot"; }
fresh_detect() { adb shell am force-stop "$PKG"; settle 1; launch_app; settle 9; detect "${1:-12}"; }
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
# words_of: every word the screen shows (not the names of its parts, which say "gallery" by themselves)
words_of() {
    python3 - <<'PY'
import xml.etree.ElementTree as ET
try:
    print(" | ".join(t for n in ET.parse("/tmp/ui.xml").getroot().iter("node") for t in (n.get("text", ""), n.get("content-desc", "")) if t))
except Exception as e:
    print("")
PY
}
fits_pictures() { ! words_of | grep -q -i -E "gallery|video"; }
# message_clear: where the "saved" message stands against the app's tabs. Prints "yes <words>" or "no <words>" or "unseen".
message_clear() {
    python3 - <<'PY'
import re, xml.etree.ElementTree as ET
def box(n): return list(map(int, re.findall(r"\d+", n.get("bounds", "0 0 0 0"))))
try: nodes = list(ET.parse("/tmp/ui.xml").getroot().iter("node"))
except Exception: nodes = []
msg = [n for n in nodes if "saved in" in n.get("text", "")]
tabs = [n for n in nodes if n.get("resource-id", "").endswith(":id/nav_container")]
if not msg or not tabs: print("unseen (message in the dump: %d, tabs: %d)" % (len(msg), len(tabs)))
else:
    m, t = box(msg[0]), box(tabs[0])
    print("%s the message ends at %d, the tabs begin at %d" % ("yes" if m[3] <= t[1] else "no", m[3], t[1]))
PY
}

# ---- a real moment, as the app itself writes one
sql "delete from ai_event_snapshot where snapshot_uid='seeds16'; delete from ai_event where event_uid='seede16';" >/dev/null
adb shell chown "$APPUID:$APPUID" "$DB" "$DB-wal" "$DB-shm" 2>/dev/null
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=320x180:rate=15:duration=6" -c:v libx264 -profile:v baseline -pix_fmt yuv420p /tmp/take.mp4
adb push /tmp/take.mp4 /data/local/tmp/take.mp4 >/dev/null
adb shell "cp /data/local/tmp/take.mp4 $SEED/take.mp4 && chown -R $APPUID:$APPUID $SEED"
adb shell "rm -rf '/sdcard/Download/Joy Creator'"
launch_app; settle 8
for frames in 1 4; do
    adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room detect-hard --es do feed --ei frames $frames >/dev/null
    for i in $(seq 1 60); do adb logcat -d -s DetectHard:V | grep -q "done feed" && break; sleep 1; done
    adb logcat -d -s DetectHard:V | grep -E "fed|done|CHECK" | sed 's/^.*DetectHard: //' | tr -d '\r'
    REAL=$(adb shell "find $SNAPS -name '*.jpg' 2>/dev/null" | tr -d '\r' | head -1)
    [ -n "$REAL" ] && break
done
REALS=$(adb shell "find $SNAPS -name '*.jpg' 2>/dev/null" | tr -d '\r' | grep -c .)
ALL=$(listed)
echo "the real moment's picture: $REAL ($(size_on_phone "$REAL") bytes; $REALS real in all); listed in Detect: $ALL"
said "a real moment was made by the app's own recorder" "$([ -n "$REAL" ] && [ "$(sql "select count(*) from ai_event_snapshot where image_uri like '%$(basename "$REAL")'")" = 1 ] && echo yes)" "$(basename "$REAL")"
[ -n "$REAL" ] || { echo "script done: nothing to delete and bring back"; return 0; }

fresh_detect 12
shot classic_with_real; texts classic_with_real 24

echo "--- 1. the classic gallery's save sheet, and its message"
if long_press_card "button_lab_close_selection"; then echo "selecting"; else echo "no selecting"; fi
tap_text "fab_gallery_batch"; settle 3
shot classic_batch_sheet; texts classic_batch_sheet 30
said "classic gallery: the batch sheet speaks of pictures (no 'gallery', no 'videos')" "$(fits_pictures && echo yes)" "$(words_of | cut -c1-300)"
tap_text "=Save"; settle 3
shot classic_save_sheet; texts classic_save_sheet 30
said "classic gallery: the save sheet speaks of pictures (no 'gallery', no 'videos')" "$(fits_pictures && has "Downloads/Joy Creator" && echo yes)" "$(words_of | cut -c1-400)"
tap_text "Copy to Downloads"
sleep 1.5
shot classic_saved_message
dump classic_saved_message; WHERE=$(message_clear)
# (run 52666307529: the message is never in the dump, on phone or tablet; only the picture can say where it stands)
case "$WHERE" in unseen*) echo "NOTE classic gallery: where the 'saved' message stands is for the eye, picture classic_saved_message ($WHERE)";; *) said "classic gallery: the 'saved' message stands above the app's tabs" "$([ "${WHERE%% *}" = yes ] && echo yes)" "$WHERE";; esac
settle 3
said "classic gallery: the picture was saved" "$([ -n "$(adb shell "ls -1 '/sdcard/Download/Joy Creator' 2>/dev/null" | tr -d '\r')" ] && echo yes)" "$(adb shell "ls -1 '/sdcard/Download/Joy Creator' 2>/dev/null" | tr -d '\r' | tr '\n' ' ')"
tap_text "button_lab_close_selection"; settle 2

echo "--- 2. the real moment to the Trash from the classic gallery, and back"
detect 6
if long_press_card "button_lab_close_selection"; then echo "selecting"; else echo "no selecting before the delete"; fi
tap_text "fab_gallery_batch"; settle 3
tap_text "=Delete"; settle 3
shot classic_delete_ask
tap_text "=Delete"; settle 6
shot classic_deleted
LEFT=$(listed)
INTRASH=$(adb shell "find /sdcard/Android/data/$PKG /data/data/$PKG -ipath '*trash*' -name '*$(basename "$REAL" .jpg)*' 2>/dev/null" | tr -d '\r' | head -1)
said "the real moment left Detect and is in the Trash" "$([ "$LEFT" = "$((ALL - 1))" ] && [ -z "$(size_on_phone "$REAL")" ] && [ -n "$INTRASH" ] && echo yes)" "$LEFT of $ALL listed; at its place: '$(size_on_phone "$REAL")' bytes; in the Trash as: $INTRASH"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay trash >/dev/null; settle 7
shot trash; texts trash 30
# The Trash never comes to rest for uiautomator, so its card and its Restore are pressed by place (as detect_save.sh does).
DENS=$(adb shell wm density | tr -d '\r' | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
FOOT=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try: print(max(int(re.findall(r"\d+", n.get("bounds", "0 0 0 0"))[3]) for n in ET.parse("/tmp/ui.xml").getroot().iter("node")))
except Exception: print("")
PY
)
hold $((WIDE / 8)) 340 1300; settle 3
shot trash_chosen
tap $((WIDE - 130)) $((${FOOT:-$HIGH} - 31 * ${DENS:-320} / 160)); settle 4
shot trash_restore_asked
adb shell rm -f /sdcard/ui.xml
texts trash_restore_asked 20
if tap_text "Internal Storage"; then echo "chose 'Internal Storage'"; else echo "the sheet's rows could not be read"; fi
settle 6; shot trash_after_restore
said "brought back from the Trash: the real picture is a file where it was" "$([ -n "$(size_on_phone "$REAL")" ] && echo yes)" "$(size_on_phone "$REAL") bytes at $REAL"
key 4; settle 2

# KNOWN-FAULT form: delete and restore are joy-creator's own (MomentDelete, TrashManager, MomentRepair), not changed here.
# A FAIL below means: a person who brings a Detect picture back from the Trash has the file again but does not see it in Detect.
adb logcat -c
fresh_detect 15
shot classic_after_restore; texts classic_after_restore 24
adb logcat -d | grep "MomentRepair" | tail -4 | cut -c1-200
BACK=$(listed)
ONE=$(sql "select count(*) from ai_event_snapshot where image_uri like '%$(basename "$REAL")'")
said "KNOWN-FAULT-IF-FAIL the restored real moment is LISTED in Detect again (classic gallery)" "$([ "$BACK" = "$ALL" ] && [ "$ONE" = 1 ] && python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep "stat_count" | grep -q "^$ALL " && echo yes)" "$BACK of $ALL in the store, its own line: $ONE; the gallery's count on screen: $(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "stat_count" | cut -c1-60)"

menu; row "detect_choice_wall"; settle 5
shot wall_after_restore; texts wall_after_restore 24
said "KNOWN-FAULT-IF-FAIL the restored real moment is LISTED in Detect again (the wall)" "$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep "detect_wall_count" | grep -q "^$ALL " && echo yes)" "the wall says: $(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "detect_wall_count" | cut -c1-60); $ALL expected"

echo "--- 3. the wall's message"
if long_press_card "detect_wall_save"; then echo "selecting"; else echo "no bar"; fi
tap_text "detect_wall_save"; settle 3
tap_text "Copy to Downloads"
sleep 1.5
shot wall_saved_message
dump wall_saved_message; WHERE=$(message_clear)
case "$WHERE" in unseen*) echo "NOTE our wall: where the 'saved' message stands is for the eye, picture wall_saved_message ($WHERE)";; *) said "our wall: the 'saved' message stands above the app's tabs" "$([ "${WHERE%% *}" = yes ] && echo yes)" "$WHERE";; esac
settle 4
shut; detect 6
menu; row "detect_choice_wall"; settle 3            # the classic gallery opens again, as before this walk
echo "script done"
