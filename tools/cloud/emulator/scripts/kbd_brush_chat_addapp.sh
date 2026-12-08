# Joybot chat row 116 (add own AI app), upright and sideways, from the Studio demo project. The screen reader never
# gets a quiet screen behind these cards, so the rows and boxes are tapped by their places on the 1080x2220 phone
# (read off screenshots of the same screens).
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done

open_chat() { tap_text "btn_ai_assistant" >/dev/null 2>&1; settle 10; }

# upright
open_chat
tap_text "id/chat_ai_apps" >/dev/null 2>&1; settle 5
tap 540 1888; settle 5
shot r116_form_up
tap 540 1811; settle 4; note_kbd row116_up
close_kbd
tap 540 1725; settle 4; note_kbd row116name_up
close_kbd
key 4; settle 3          # the form
key 4; settle 6          # the chat

rot 1; settle 3
open_chat
shot r116_chat_side
tap_text "id/chat_ai_apps" >/dev/null 2>&1; settle 5
shot r116_list_side
tap 1060 827; settle 5
shot r116_form_side
tap 1100 700; settle 4; note_kbd row116_side
close_kbd
shot r116_form_side_after
rot 0
finish_script
exit 0
