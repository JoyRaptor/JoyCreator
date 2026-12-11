# Rows 76, 72, 74: video bitrate, screen recording bitrate and audio bitrate (the custom-value boxes in Settings).
# KBD-r 12-11: trimmed to the rows that reached their box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro

# 76 video bitrate > custom
hub "Resolution, frame rate, bitrate"
list_ui video
scroll_tap "row_bitrate"
list_ui video_bitrate
scroll_tap "Custom" 3
check row076
# 72 screen recording bitrate
hub "recording your screen"
list_ui screenrec; shot screenrec
scroll_tap "row_bitrate"
list_ui screenrec_bitrate
scroll_tap "Manual" 2 || scroll_tap "Custom" 2
check row072
# 74 audio bitrate
hub "Record sound, microphone"
list_ui audio; shot audio
scroll_tap "row_audio_advanced"
list_ui audio_adv; shot audio_adv
scroll_tap "Bitrate" 3
list_ui audio_br
check row074
finish
