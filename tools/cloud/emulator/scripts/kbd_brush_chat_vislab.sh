# Row 115 in VisLab. Its moving picture has taken the emulator down before, so the music is paused first.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }

through_intro
settle 3
big_heap
adb logcat -c

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    adb shell am force-stop "$PKG"; settle 1
    probe --es do watch
    adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" >/dev/null
    settle 14
    turn_to $side
    tap_text "Pause" >/dev/null 2>&1; settle 3
    shot "room_vislab_$s"
    if ! tap_text "=Joybot" >/dev/null 2>&1; then probe --es do joybot; say "vislab_$s: pressed his button through the probe"; fi
    settle 12
    shot "chat_vislab_$s"
    if typing "row115_vislab_$s" id:chat_input; then
        settle 6
        note_kbd "row115_vislab_${s}_later"
        close_kbd
    fi
done

rot 0
finish_script
exit 0
