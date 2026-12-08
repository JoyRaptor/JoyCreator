# Rows 71-77: dual camera margin, screen recording bitrate and split size, audio bitrate, Motion Lab value,
# video bitrate and split size.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro

# 76 video bitrate > custom
hub "Resolution, frame rate, bitrate"
list_ui video
scroll_tap "row_bitrate"
list_ui video_bitrate
scroll_tap "Custom" 3
check row076
# 77 video split size > custom
hub "Resolution, frame rate, bitrate"
scroll_tap "row_video_splitting"
list_ui split1; shot split1
if [ -z "$(box_point)" ]; then scroll_tap "Enable Video Splitting" 2 || scroll_tap "Enable" 2; list_ui split2; shot split2; fi
scroll_tap "Custom" 4
list_ui split3
check row077
# 71 dual camera PiP margin
hub "Resolution, frame rate, bitrate"
scroll_tap "row_dual_camera_settings"
list_ui dual; shot dual
scroll_tap "row_pip_margin"
check row071
# 72 screen recording bitrate
hub "recording your screen"
list_ui screenrec; shot screenrec
scroll_tap "row_bitrate"
list_ui screenrec_bitrate
scroll_tap "Manual" 2 || scroll_tap "Custom" 2
check row072
# 73 screen recording split size
hub "recording your screen"
scroll_tap "row_video_splitting"
list_ui srsplit1; shot srsplit1
if [ -z "$(box_point)" ]; then tap_text "Enable" ; settle 3; list_ui srsplit2; shot srsplit2; fi
scroll_tap "Custom" 4
list_ui srsplit3
check row073
# 74 audio bitrate
hub "Record sound, microphone"
list_ui audio; shot audio
scroll_tap "row_audio_advanced"
list_ui audio_adv; shot audio_adv
scroll_tap "Bitrate" 3
list_ui audio_br
check row074
# 75 Motion Lab value
hub "when something moves"
list_ui motion; shot motion
scroll_tap "row_motion_sensitivity"
list_ui motion_sens; shot motion_sens
if [ -z "$(box_point)" ]; then scroll_tap "Custom" 4 || scroll_tap "value" 3; list_ui motion_sens2; fi
check row075
finish
