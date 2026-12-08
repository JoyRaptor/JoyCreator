# Row 115 inside the rooms: lobby, Library, TextLab, SpriteLab, VisLab, Avatar Studio, JoyBrush. Each: press that
# room's Joybot button, tap the chat message box, picture. Upright and sideways (a phone), or both ways on a tablet.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | sed 's/.*com.fadcam.beta\///; s/ .*//'; }
chat_open() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "id/chat_input" | grep -qv '^0$'; }

# room <name> <how to press Joybot: needle, or "probe">
room() {
    local name="$1" press="$2"
    if [ "$press" = probe ]; then
        probe --es do joybot; settle 6
    else
        tap_text "$press" >/dev/null 2>&1 || { probe --es do joybot; say "$name: pressed his button through the probe"; }
        settle 8
    fi
    probe --es do state
    say "$name: front=$(front) $(adb logcat -d -s JoybotProbe:I | grep 'PROBE state' | tail -1 | sed 's/.*PROBE state//')"
    shot "chat_$name"
    typing "row115_$name" id:chat_input
    close_kbd
    chat_open && { tap_text "id/chat_back" >/dev/null 2>&1 || key 4; settle 4; }
}

through_intro
settle 3
adb logcat -c

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    rot $side
    probe --es do watch

    adb shell am force-stop "$PKG"; launch_app; settle 10
    probe --es do watch
    for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
    room "lobby_$s" "lobby_bot"

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.MainActivity" -a com.fadcam.ACTION_SHOW_RECORDS >/dev/null; settle 10
    probe --es do watch
    room "library_$s" "action_joybot"

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null; settle 12
    probe --es do watch
    room "textlab_$s" "=Joybot"

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" >/dev/null; settle 10
    shot "sprite_room_$s"
    probe --es do watch
    room "spritelab_$s" "=Joybot"

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" >/dev/null; settle 12
    shot "vislab_room_$s"
    probe --es do watch
    room "vislab_$s" probe

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null; settle 14
    shot "avatar_room_$s"
    probe --es do watch
    room "avatar_$s" "=Joybot"

    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12
    tap_text "Joybot" >/dev/null 2>&1; settle 3
    xy=$(box_point last)
    if [ -n "$xy" ]; then
        # the way into his chat from JoyBrush: type in the ask box, then Send
        adb shell input tap $xy; settle 3
        adb shell input text hello; settle 2
        tap_text "=Send" >/dev/null 2>&1; settle 8
        close_kbd
        say "joybrush_$s: front=$(front)"
        shot "chat_joybrush_$s"
        typing "row115_joybrush_$s" id:chat_input
        close_kbd
    else
        say "row115_joybrush_$s: no ask box"
    fi
done
rot 0
finish_script
exit 0
