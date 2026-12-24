#!/usr/bin/env bash
# KBD-r2 (12-24): rows 59, 61, 67 whose boxes are gone, 69 (classic Trash > Delete All) and 71 (dual camera margin).
# 59 and 61 lived on the old Remote tab. Remote was rebuilt (12-23): the page has no box to type in, checked here from top to
# bottom. 67 was RecordsOptionsBottomSheet, which no longer exists in the source; its twin (row 66) is in kbd_shell_d.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 3

# 59 / 61: Remote, scrolled to its end: a text box here would need its own keyboard check
fresh_main --es open_overlay remote
shot remote; list_ui remote
if has "On your network" || has "Remote"; then
    for i in 1 2 3 4 5; do
        if [ -n "$(box_point)" ]; then say "row059_061: Remote HAS A TEXT BOX again"; echo "row059_061: add a keyboard check for Remote's new box" >> "$OUT/noroute.txt"; shot remote_box; break; fi
        swipe 540 1600 540 700 400; settle 2
    done
    say "row059_061: no text box on Remote"; shot remote_end
else
    echo "row059_061: Remote did not open" >> "$OUT/noroute.txt"
fi

# 69: one recording goes to Trash, then classic Trash > Delete All, type DELETE
fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Library" 4; settle 5
tap_text "Video options"; settle 3
scroll_tap "=Delete" 6
tap_text "Remove this recording"; settle 5
fresh_main --es open_overlay trash
tap 1017 2100; settle 3
scroll_tap "Classic" 3; settle 4
shot trash; list_ui trash
tap_text "button_empty_all_trash" || tap_text "=DELETE ALL"; settle 3
check row069

# 71: both cameras chosen beforehand (the emulator can't film with two, and the row only shows for both)
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" > /tmp/prefs.xml 2>/dev/null
python3 - <<'PY'
import re
x = open("/tmp/prefs.xml", encoding="utf-8").read()
x = re.sub(r'\s*<string name="camera_selection">[^<]*</string>', "", x)
x = re.sub(r'\s*<boolean name="dual_camera_enabled"[^>]*/>', "", x)
open("/tmp/prefs2.xml", "w", encoding="utf-8").write(x.replace("</map>",
    '    <string name="camera_selection">DUAL_PIP</string>\n    <boolean name="dual_camera_enabled" value="true" />\n</map>'))
PY
adb push /tmp/prefs2.xml /data/local/tmp/kbd_prefs.xml >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/kbd_prefs.xml shared_prefs/app_prefs.xml"
hub "both cameras, seen live"
shot camera_page; list_ui camera_page
scroll_tap "=Both cameras" 8
list_ui both
scroll_tap "Edges" 4; settle 3
shot dual; list_ui dual
MAXY=2050 scroll_tap "row_pip_margin" 6
check row071
finish
