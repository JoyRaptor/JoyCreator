# Second look at the rows that showed something under the keyboard (060, 065, 072, 074): each is opened twice,
# pictured at 4 s and 10 s, then with the keyboard closed (so the whole sheet is seen). 076 is the control.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
seed_recordings 2

# probe <label>: tap the box, two pictures, window facts, then the sheet without the keyboard
probe() {
    typing "${1}_a" || return 1
    settle 6; note_kbd "${1}_b"
    adb shell dumpsys window windows | grep -E "Window #|sim=|mFrame=|mVisibleInsets=|mContentInsets=" | head -60 > "$OUT/window_$1.txt"
    adb shell dumpsys window InputMethod | grep -E "mFrame=|mContentInsets=|mGivenContentInsets=" > "$OUT/ime_$1.txt"
    list_ui "$1"
    close_kbd; shot "${1}_closed"
    typing "${1}_again"
    close_kbd
}

for n in 1 2; do
    hub "recording your screen"; scroll_tap "row_bitrate"; scroll_tap "Manual" 2 || scroll_tap "Custom" 2
    probe "row072_$n"
    hub "Record sound, microphone"; scroll_tap "row_audio_advanced"; scroll_tap "Bitrate" 3
    probe "row074_$n"
    fresh_main --es open_overlay library; tap_text "Sort, view and more"; settle 2; scroll_tap "Classic Records" 4; settle 5
    tap_text "Video options"; settle 3; scroll_tap "Rename" 5
    probe "row060_$n"
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.WatchMainActivity" >/dev/null; settle 8
    swipe 900 1100 150 1100 300; settle 3
    tap_text "Video options"; settle 3; scroll_tap "Rename" 4
    probe "row065_$n"
done
hub "Resolution, frame rate, bitrate"; scroll_tap "row_bitrate"; scroll_tap "Custom" 3
probe "row076_1"
finish
