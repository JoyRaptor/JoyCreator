# Row 75: Motion Lab Sensitivity > Set value.
# KBD-r 12-11: trimmed to the row that reached its box and judged it on the emulator (see tasks/POINTS.md KBD-r).
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro

# 75 Sensitivity > Set value
hub "when something moves"
scroll_tap "Sensitivity" 4
tap_text "Set value"; settle 3
check row075
finish
