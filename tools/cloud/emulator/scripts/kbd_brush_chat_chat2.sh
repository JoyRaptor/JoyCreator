# Joybot chat rows 116 (add own AI app) and 119 (model search), upright and sideways, from the Studio demo project.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done

chat_open() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "id/chat_input" | grep -qv '^0$'; }
open_chat() { chat_open && return 0; tap_text "btn_ai_assistant" >/dev/null 2>&1; settle 10; }
close_chat() { close_kbd; chat_open && { tap_text "id/chat_back" >/dev/null 2>&1; settle 5; }; }

# These pop-ups often never go quiet enough for uiautomator: try harder, and fall back to the row's place on screen
# (read off an earlier screenshot of the same 1080x2220 phone).
dump() {
    local i
    for i in $(seq 1 10); do
        rm -f /tmp/ui.xml
        adb shell rm -f /sdcard/ui.xml
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml 2>/dev/null && break
        sleep 2
    done
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
}
tap_row() {   # tap_row <needle> <x upright> <y upright> <x side> <y side>
    tap_text "$1" && return
    if [ $side = 0 ]; then tap $2 $3; else tap $4 $5; fi
    echo "tapped '$1' by its place"
}

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    rot $side; settle 3
    open_chat
    tap_text "id/chat_ai_apps" >/dev/null 2>&1; settle 5
    shot "r116_list_$s"
    # by its place: the screen reader reports this card's rows where they were while it was still arriving
    if [ $side = 0 ]; then tap 540 1888; else tap 1060 827; fi; settle 5
    shot "r116_form_$s"; list_ui "r116_form_$s"
    typing "row116_$s" last
    close_kbd
    typing "row116name_$s" 0
    close_kbd; tap_text "=Cancel" >/dev/null 2>&1 || key 4; settle 3
    open_chat
    tap_text "id/chat_model_label" >/dev/null 2>&1; settle 5
    shot "r119_switch_$s"
    tap_row "Find and star more models" 540 1892 1060 832; settle 6
    shot "r119_picker_$s"
    typing "row119_$s" 0
    close_kbd; tap_text "=Close" >/dev/null 2>&1 || key 4; settle 3
    close_chat
done
rot 0
finish_script
exit 0
