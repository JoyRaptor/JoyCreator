# W1-P115: the dialogs and sheets outside Studio (shared picker, text box, settings backup, lock boxes, custom
# notification, two-camera info), one picture each, before and after their restyle. Nothing is saved.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
pic() { shot "$1"; list_ui "$1"; say "SHOT $1"; }
back() { key 4; settle 2; }
hub() { fresh_main --es open_overlay settings; }
page() { hub; MAXY=1780 scroll_tap "$1" 14 && settle 3; }
# the pages of the classic list, for rows the hub does not hold
classic() { fresh_main --ei navigate_to_tab 4; }

page "Audio" && { scroll_tap "Input source" 3 && { pic picker; back; }; scroll_tap "Advanced" 3 && { pic picker_advanced; back; }; }
page "Video player" && { scroll_tap "Quick speed" 3 && { pic picker_speed; back; }; }
page "Watermark" && { scroll_tap "Custom watermark text" 5 && { pic text_box; back; }; }
page "Back up settings" && pic backup_sheet
page "Recording notification" && { pic notification_page
    scroll_tap "Preset" 3 && { pic notification_presets; scroll_tap "Custom" 3 && { settle 2; pic notification_custom; back; }; }; }
page "Camera video" && { scroll_tap "Dual" 8 && { settle 3; pic dual_page
    tap_text "info" >/dev/null 2>&1 || scroll_tap "About" 4; settle 3; pic dual_info; }; }
page "Lock and privacy" && { pic lock_page
    scroll_tap "Tab" 3 || scroll_tap "Lock" 3; settle 3; pic lock_box
    scroll_tap "Set PIN" 3 && { settle 3; pic lock_pin; back; }; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && say "FAIL a crash, see crashes.txt" || say "PASS no crash"
