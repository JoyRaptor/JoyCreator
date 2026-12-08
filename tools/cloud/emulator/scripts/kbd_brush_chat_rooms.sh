# Row 115 inside the rooms: lobby, SpriteLab, TextLab, VisLab, Avatar Studio. Each: press that room's Joybot button,
# tap the chat message box, picture. Also the AI settings pop-up (row 118) opened from inside one room.
# kbd_brush_chat_rooms.sh runs upright; kbd_brush_chat_rooms_side.sh sets SIDE=1 and sources this.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"
SIDE=${SIDE:-0}
s=$([ $SIDE = 0 ] && echo up || echo side)

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | sed 's/.*com.fadcam.beta\///; s/ .*//'; }
chat_open() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "id/chat_input" | grep -qv '^0$'; }

# fresh <am start args...>: a new process that the probe watches from the start, then the room, then turned
fresh() {
    adb shell am force-stop "$PKG"; settle 1
    probe --es do watch
    [ $# -gt 0 ] && adb shell am start "$@" >/dev/null
    settle 14
    turn_to $SIDE
}
# room <name> <needle of its Joybot button>
room() {
    local name="$1_$s"
    shot "room_$name"
    if ! { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$2" | grep -qv '^0$'; }; then
        probe --es do joybot; say "$name: pressed his button through the probe"
    else
        tap_text "$2" >/dev/null 2>&1
    fi
    settle 9
    probe --es do state
    say "$name: front=$(front) $(adb logcat -d -s JoybotProbe:I | grep 'PROBE state' | tail -1 | sed 's/.*PROBE state//')"
    shot "chat_$name"
    typing "row115_$name" id:chat_input
    close_kbd
}

through_intro
settle 3
big_heap
adb logcat -c

ROOMS=${ROOMS:-"lobby spritelab textlab vislab avatar"}
want() { case " $ROOMS " in *" $1 "*) return 0 ;; esac; return 1; }

if want lobby; then
    fresh; launch_app; settle 12; turn_to $SIDE
    for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
    room lobby "lobby_bot"
    # row 118 inside this room
    tap_text "id/chat_settings" >/dev/null 2>&1; settle 5
    typing "row118_lobby_$s" 1
    close_kbd
fi
if want spritelab; then
    fresh
    probe --es do seed; settle 10; turn_to $SIDE
    room spritelab "=Joybot"
fi
if want avatar; then
    fresh -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity"
    room avatar "Joybot"
fi
if want textlab; then
    fresh -n "$PKG/cc.joycreator.textlab.TextLabActivity"
    room textlab "Joybot, your helper"
fi
if want vislab; then
    fresh -n "$PKG/com.fadcam.vislab.room.VisLabActivity"
    room vislab "=Joybot"
fi

rot 0
finish_script
exit 0
