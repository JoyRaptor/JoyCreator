# Joybot chat rows 115 (message box), 116 (add own AI app), 118 (AI settings), 119 (model search), reached from the
# Studio demo project's Joybot button. Upright the chat is its own screen; sideways it stands inside Studio.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio

front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | sed 's/.*com.fadcam.beta\///; s/ .*//'; }
chat_open() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "id/chat_input" | grep -qv '^0$'; }
open_chat() {
    chat_open && return 0
    tap_text "btn_ai_assistant" >/dev/null 2>&1 || { shot no_joybot_button; list_ui no_joybot_button; return 1; }
    settle 10
}
back_to_chat() { close_kbd; chat_open && return 0; key 4; settle 3; chat_open || open_chat; }

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    rot $side; settle 3
    open_chat
    say "chat_host_$s: $(front)"
    shot "chat_$s"; list_ui "chat_$s"
    # row 115
    typing "row115_studio_$s" id:chat_input
    close_kbd
    # row 116
    back_to_chat
    tap_text "id/chat_ai_apps" >/dev/null 2>&1; settle 4
    shot "r116_list_$s"
    tap_text "Add your own" >/dev/null 2>&1; settle 3
    typing "row116_$s" last
    close_kbd
    typing "row116name_$s" 0
    close_kbd; tap_text "=Cancel" >/dev/null 2>&1 || key 4; settle 3
    # row 118: key (top), then the model boxes, then the service address at the bottom
    back_to_chat
    tap_text "id/chat_settings" >/dev/null 2>&1; settle 4
    shot "r118_dialog_$s"; list_ui "r118_dialog_$s"
    typing "row118key_$s" 0
    close_kbd
    typing "row118model_$s" 1
    close_kbd
    typing "row118_$s" last
    # with the keyboard up, drag the card's body upwards as a person would to reach the lower boxes
    if [ $side = 0 ]; then swipe 540 800 540 400 400; else swipe 1110 500 1110 200 400; fi
    settle 2
    shot "row118_scrolled_$s"; list_ui "row118_scrolled_$s"
    typing "row118bottom_$s" last
    close_kbd; tap_text "=Cancel" >/dev/null 2>&1 || key 4; settle 3
    # row 119: the model name at the top > Find and star more models
    back_to_chat
    tap_text "id/chat_model_label" >/dev/null 2>&1; settle 4
    shot "r119_switch_$s"; list_ui "r119_switch_$s"
    tap_text "Find and star more models" >/dev/null 2>&1; settle 6
    shot "r119_picker_$s"
    typing "row119_$s" 0
    close_kbd; key 4; settle 3
    # close the chat before turning
    close_kbd; chat_open && { tap_text "id/chat_back" >/dev/null 2>&1; settle 5; }
done
rot 0
finish_script
exit 0
