# Row 115 on the tablet held upright, why the chat box was pictured under the keyboard: Avatar Studio and Studio.
# At several moments after the tap it records the picture, where the panel is laid out, the app's windows and how many
# frames the app has drawn. Typing a letter at the end tells a window that never redrew from a panel that never moved.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
frames() { adb shell dumpsys gfxinfo "$PKG" | grep -m1 "Total frames rendered" | tr -d '\r'; }
panel() {
    dump
    python3 - /tmp/ui.xml <<'PY'
import sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("dump failed"); sys.exit(0)
got = [n.get("resource-id").split("/")[-1] + " " + n.get("bounds") for n in root.iter("node")
       if n.get("resource-id", "").split("/")[-1] in ("chat_root", "chat_panel", "chat_input")]
print("; ".join(got) or "no chat in dump")
PY
}
moment() {   # <name>
    say "$1: $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1) | $(frames) | $(panel)"
    shot "$1"
    adb shell dumpsys window windows | grep -E "^  Window #|mFrame=|mDrawState|mHasSurface|sim=|mSystemUiVisibility|mVisibleInsets|mGivenInsets" > "$OUT/win_$1.txt"
}
diagnose() {   # <name>
    local xy
    xy=$(box_point id:chat_input)
    if [ -z "$xy" ]; then say "$1: NO TEXT BOX FOUND"; shot "$1_nobox"; return 1; fi
    moment "$1_before"
    adb shell input tap $xy
    settle 5;  moment "$1_5s"
    settle 15; moment "$1_20s"
    settle 25; moment "$1_45s"
    adb shell input text hello; settle 8; moment "$1_typed"
    close_kbd; settle 5; moment "$1_closed"
}

through_intro
settle 3
big_heap
adb logcat -c

adb shell am force-stop "$PKG"; settle 1
adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null
settle 14
turn_to 1
tap_text "Joybot" >/dev/null 2>&1; settle 6
tap_text "Talk to Joybot" >/dev/null 2>&1; settle 12
diagnose avatar

adb shell am force-stop "$PKG"; settle 1
launch_app; settle 12
turn_to 1
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
tap_text "demo project" >/dev/null 2>&1; settle 25
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
tap_text "btn_ai_assistant" >/dev/null 2>&1; settle 12
diagnose studio

adb logcat -d | grep -E "Choreographer|Davey|OpenGLRenderer|BufferQueue|dequeueBuffer|eglSwap|HWUI|ANR" > "$OUT/logcat_draw.txt"
rot 0
finish_script
exit 0
