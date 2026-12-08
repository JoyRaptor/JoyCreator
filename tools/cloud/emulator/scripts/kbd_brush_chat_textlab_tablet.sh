# Row 115, TextLab on the tablet held upright and sideways: Avatar Studio hid its chat box under the keyboard there,
# and TextLab has the same window setting. Waits for the chat, and pictures late so the keyboard is drawn.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }

through_intro
settle 3
big_heap
adb logcat -c

# TextLab only stands upright, and its moving preview never lets the screen reader answer: tap the button and the
# chat box by their places on the 1800x2560 tablet (read off screenshots of the same screen).
adb shell am force-stop "$PKG"; settle 1
adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
settle 20
turn_to 1
settle 8
tap 1744 100; settle 15
shot chat_textlab_tall
tap 500 2386; settle 6; note_kbd row115_textlab_tall
settle 12; note_kbd row115_textlab_tall_later
adb shell dumpsys window | grep -i -m6 'InputMethod' > "$OUT/ime_window.txt"
close_kbd

rot 0
finish_script
exit 0
