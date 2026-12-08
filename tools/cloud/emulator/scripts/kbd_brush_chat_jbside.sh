# JoyBrush rows 43, 52, 53 sideways (the screen is turned after each app start, so it really is sideways).
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

start_jb() { adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12; turn_to 1; }
seen() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

start_jb
seen "Layer 1" || { tap_text "=Layers" >/dev/null 2>&1; settle 3; }
tap_text "Layer 1" >/dev/null 2>&1; settle 3
shot r43_panel_side; list_ui r43_panel_side
typing row043_side 0
done_box

start_jb
tap_text "tap again for the brushes" >/dev/null 2>&1; settle 3
tap_text "=Unibrush" >/dev/null 2>&1; settle 2
hold_text "=Calligraphy" 1200 >/dev/null 2>&1; settle 4
shot r52_editor_side; list_ui r52_editor_side
tap_text "=New brush" >/dev/null 2>&1 || tap_text "Save these settings as a new mode" >/dev/null 2>&1; settle 4
shot r52_dialog_side; list_ui r52_dialog_side
typing row052_side 0
done_box

adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.library.DrawingsActivity" >/dev/null; settle 8
turn_to 1
hold_text "Long press to rename" 1300 >/dev/null 2>&1; settle 3
tap_text "=Rename" >/dev/null 2>&1; settle 3
shot r53_dialog_side
typing row053_side 0
done_box
rot 0
finish_script
exit 0
