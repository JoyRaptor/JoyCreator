# Row 115, what the earlier room runs could not judge. Avatar Studio's button opens a help sheet first, with
# "Talk to Joybot" leading to the chat. TextLab again, with a longer wait so the keyboard is drawn in the picture.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
fresh() {
    adb shell am force-stop "$PKG"; settle 1
    probe --es do watch
    adb shell am start -n "$1" >/dev/null
    settle 14
    turn_to "$2"
}
# chat_box <name>: tap the chat box, then picture twice (the keyboard can be drawn late)
chat_box() {
    typing "row115_$1" id:chat_input || return
    settle 8
    note_kbd "row115_$1_later"
    close_kbd
}

through_intro
settle 3
big_heap
adb logcat -c

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    fresh "$PKG/cc.joycreator.avatar.AvatarRoomActivity" $side
    tap_text "Joybot" >/dev/null 2>&1; settle 6
    tap_text "Talk to Joybot" >/dev/null 2>&1; settle 10
    shot "chat_avatar_$s"
    chat_box "avatar_$s"
done
for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    fresh "$PKG/cc.joycreator.textlab.TextLabActivity" $side
    tap_text "Joybot, your helper" >/dev/null 2>&1; settle 10
    chat_box "textlab_$s"
done

rot 0
finish_script
exit 0
