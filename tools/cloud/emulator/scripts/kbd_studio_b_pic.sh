# Rows 28 (type a property value), 29 (mask angle), 40 (puppet pin name): the picture layer's drawer.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_pic() {
    open_project kbd-b-main
    hold 540 680; settle 4
    tap_text "Got it" >/dev/null 2>&1; settle 2
}
# row 28
open_pic
tap_text "=50%"; settle 4; see row028_up_popup
typing row028_up; close_kbd
open_pic
turned
tap_text "=50%"; settle 4; see row028_side_popup
typing row028_side; close_kbd
rot 0
# row 29: look at the Mask tab first
open_pic
tap_text "=Mask"; settle 3; see row029_masktab
tap_text "Rectangle" >/dev/null 2>&1 || tap_text "=Rect" >/dev/null 2>&1; settle 3; see row029_mask_on
# row 40: pins, then the lowest pin's name box
open_pic
tap_text "=Puppet"; settle 3; see row040_tab
tap_text "Pin tool"; settle 2
tap 540 800; settle 2
tap 540 900; settle 2
tap 540 1000; settle 2
see row040_pins
typing row040_up -1; close_kbd
finish_script
