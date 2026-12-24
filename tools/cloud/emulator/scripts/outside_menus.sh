# The menus outside Studio, one picture each, for the worst-first list: Settings and its pages, the classic Records menus,
# the player's gear, the Library's options. Results: $OUT/res.txt. Nothing is changed or saved.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2
pic() { shot "$1"; list_ui "$1"; say "SHOT $1"; }
back() { key 4; settle 2; }

# the Settings hub and the pages behind its rows
fresh_main --es open_overlay settings; pic hub
for row in "Video" "Audio" "Watermark" "Appearance" "Notification" "Storage" "Playback speed and quick" "Backup" "Security"; do
    n=$(echo "$row" | tr -cd 'A-Za-z' | cut -c1-12)
    fresh_main --es open_overlay settings
    MAXY=1780 scroll_tap "$row" 14 && { settle 3; pic "set_$n"
        case "$row" in
            Video) scroll_tap "Resolution" 6 && { pic set_picker_resolution; back; };;
            Notification) scroll_tap "Custom" 6 && { pic set_custom_notification; back; };;
        esac; }
done

# the classic Settings tab and its mode pop-up
fresh_main --ei navigate_to_tab 4; pic classic_settings
tap_text "Mode" >/dev/null 2>&1 && { settle 3; pic classic_settings_mode; back; } || say "MISS settings mode button"

# Library options, then the classic Records and its two menus
fresh_main --es open_overlay library; pic library
tap_text "Sort, view and more" && { settle 3; pic library_options
    scroll_tap "Classic Library" 4 && { settle 5; pic classic_records
        tap_text "menu_button" >/dev/null 2>&1 && { settle 3; pic record_item_menu; back; } || say "MISS item menu"
        tap_text "More options" >/dev/null 2>&1 && { settle 3; pic records_sidebar; back; } || say "MISS records menu button"
        tap_text "FadCam_Back" >/dev/null 2>&1 || tap 300 600
        settle 6
        for i in 1 2 3 4; do
            tap 540 700; settle 1.5
            tap_text "exo_settings" >/dev/null 2>&1 && break
        done
        settle 3; pic player_gear
        scroll_tap "Playback speed" 4 && { pic player_speed; back; }
    }; }

# the dual camera page, reached through Settings
fresh_main --es open_overlay settings
MAXY=1780 scroll_tap "Dual" 14 && { settle 3; pic set_dual; }
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && say "FAIL a crash, see crashes.txt" || say "PASS no crash"
