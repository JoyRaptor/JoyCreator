# Joybot chat rows 116 (add own AI app) and 119 (model search), upright and sideways, from the Studio demo project.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done

chat_open() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "id/chat_input" | grep -qv '^0$'; }
open_chat() { chat_open && return 0; tap_text "btn_ai_assistant" >/dev/null 2>&1; settle 10; }
close_chat() { close_kbd; chat_open && { tap_text "id/chat_back" >/dev/null 2>&1; settle 5; }; }

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    rot $side; settle 3
    open_chat
    tap_text "id/chat_ai_apps" >/dev/null 2>&1; settle 5
    shot "r116_list_$s"
    tap_text "Add your own" || say "row116_$s: row not found"; settle 5
    shot "r116_form_$s"; list_ui "r116_form_$s"
    typing "row116_$s" last
    close_kbd
    typing "row116name_$s" 0
    close_kbd; tap_text "=Cancel" >/dev/null 2>&1 || key 4; settle 3
    open_chat
    tap_text "id/chat_model_label" >/dev/null 2>&1; settle 5
    shot "r119_switch_$s"
    tap_text "Find and star more models" || say "row119_$s: row not found"; settle 6
    shot "r119_picker_$s"
    typing "row119_$s" 0
    close_kbd; tap_text "=Close" >/dev/null 2>&1 || key 4; settle 3
    close_chat
done
rot 0
finish_script
exit 0
