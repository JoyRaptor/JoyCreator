# Row 115, TextLab on the tablet held upright and sideways: Avatar Studio hid its chat box under the keyboard there,
# and TextLab has the same window setting. Waits for the chat, and pictures late so the keyboard is drawn.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }

through_intro
settle 3
big_heap
adb logcat -c

for side in 1 0; do
    s=$([ $side = 0 ] && echo wide || echo tall)
    adb shell am force-stop "$PKG"; settle 1
    probe --es do watch
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
    settle 20
    turn_to $side
    settle 8
    xy=""
    for k in 1 2 3; do
        tap_text "Joybot, your helper" >/dev/null 2>&1 || probe --es do joybot
        settle 12
        xy=$(box_point id:chat_input)
        [ -n "$xy" ] && break
    done
    shot "chat_textlab_$s"
    if typing "row115_textlab_$s" id:chat_input; then
        settle 10
        note_kbd "row115_textlab_${s}_later"
        close_kbd
    fi
done

rot 0
finish_script
exit 0
