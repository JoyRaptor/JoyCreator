# Rows 54-58 (Library search and rename, Settings search, Debug log, custom notification), 62, 63.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2

# 54 Library search
fresh_main --es open_overlay library
shot library; list_ui library
check row054
# 55 Library item > Rename
fresh_main --es open_overlay library
list_ui library2
tap_text "FadCam_Back" >/dev/null 2>&1 || true
dump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "FadCam_Back" 0)
[ -z "$xy" ] && xy="270 440"
hold $xy 1300; settle 4
shot row055_sheet; list_ui item_sheet
tap_text "=Rename" || tap_text "Rename"; settle 3
check row055

# 56 Settings search
fresh_main --es open_overlay settings
shot settings; list_ui settings
check row056
# 57 Debug log search
hub "Read, search and share"
shot row057_sheet; list_ui debug_log
if [ -z "$(box_point)" ]; then tap_text "Search" ; settle 2; list_ui debug_log2; fi
check row057
# 58 custom notification title and text
hub "while recording, and its Stop"
shot notif_screen; list_ui notif
tap_text "Notification Style" || tap_text "row_notification"; settle 3
list_ui notif_picker
scroll_tap "=Custom Text" 3
settle 2
shot row058_sheet; list_ui notif_editor
check row058 0
check row058b 1

# 62 rename app shortcut
hub "Pin start, stop"
shot shortcuts; list_ui shortcuts
scroll_tap "rename" 5 || scroll_tap "Edit" 3
settle 2
shot row062_after_tap; list_ui shortcuts2
if [ -z "$(box_point)" ]; then tap_text "Rename"; settle 3; list_ui shortcuts3; fi
check row062
# 63 custom watermark text
hub "branding stamped"
shot watermark; list_ui watermark
scroll_tap "custom_text" 6 || scroll_tap "Custom" 6
settle 2
shot row063_after_tap; list_ui watermark2
check row063
finish
