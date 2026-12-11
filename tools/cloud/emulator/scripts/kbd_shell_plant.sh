# Fail-first for the kbd_shell_* overlap check (KBD-r): the same Library search box as row 54, but the check is told the
# keyboard reaches up into the box (KBD_PLANT), so a box that sits clear of the real keyboard must be reported as hidden.
# EXPECTED RESULT: the script FAILS (exit 1, "KEYBOARD OVERLAP FAULTS" with row054_up). A green run means the check is blind.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
export KBD_PLANT=1
through_intro
seed_recordings 2
fresh_main --es open_overlay library
shot library; list_ui library
NO_SIDE=1 check row054
finish
