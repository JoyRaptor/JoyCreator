# Rows 29 (mask angle), 40 (puppet pin name) and row 28 sideways (through the drawer's own layout buttons).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_pic() {
    open_project kbd-b-main
    hold 540 680; settle 4
    tap_text "Got it" >/dev/null 2>&1; settle 2
}
# row 40: pins on the picture, then type into the lowest pin's name box
open_pic
tap_text "=Puppet"; settle 3
tap_text "Pin tool" >/dev/null 2>&1 || tap_text "=Pin"; settle 2
tap 540 520; settle 3
see row040_pin1
tap 470 600; settle 2
tap 600 600; settle 2
see row040_pins
typing row040_up -1; close_kbd
# turned with the pins there
turned
see row040_side_open
typing row040_side -1; close_kbd
rot 0
# row 29
open_pic
tap_text "=Mask"; settle 3
tap_text "Add a mask shape"; settle 3; see row029_addmenu
tap_text "Rectangle" >/dev/null 2>&1 || tap_text "Ellipse" >/dev/null 2>&1; settle 3; see row029_shape
tap_text "°"; settle 4; see row029_up_popup
typing row029_up; close_kbd
# row 29 sideways: turn with the mask tab open, then tap the angle
key 4; settle 2; see row029_after_back
turned
see row029_side_open
tap_text "°"; settle 4; see row029_side_popup
typing row029_side; close_kbd
rot 0
# row 28 sideways: the little floating picture sits over the value column; the drawer's layout buttons move it
open_pic
turned
tap_text "Drawer beside the picture"; settle 3; see row028_side_beside
tap_text "=50%"; settle 4; see row028_side_popup
typing row028_side
close_kbd
rot 0
finish_script
