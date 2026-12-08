# JoyBrush rows 42 (Ask Joybot box), 43 (layer name), 52 (new brush name), 53 (rename drawing), upright and sideways.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"

start_jb() { adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12; }

for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    start_jb
    rot $side
    # row 42
    tap_text "Joybot" >/dev/null 2>&1; settle 3
    shot "r42_panel_$s"
    typing "row042_$s" last
    done_box
    # row 43
    start_jb
    tap_text "=Layers" >/dev/null 2>&1; settle 3
    tap_text "Layer 1" >/dev/null 2>&1; settle 3
    shot "r43_panel_$s"; list_ui "r43_panel_$s"
    typing "row043_$s" 0
    done_box
    # row 52
    start_jb
    tap_text "tap again for the brushes" >/dev/null 2>&1; settle 3
    tap_text "=Unibrush" >/dev/null 2>&1; settle 2
    shot "r52_shelf_$s"; list_ui "r52_shelf_$s"
    hold_text "=Calligraphy" 1200 >/dev/null 2>&1; settle 4
    shot "r52_editor_$s"; list_ui "r52_editor_$s"
    tap_text "=New brush" >/dev/null 2>&1 || tap_text "Save these settings as a new mode" >/dev/null 2>&1; settle 4
    shot "r52_dialog_$s"; list_ui "r52_dialog_$s"
    typing "row052_$s" 0
    done_box
    # row 53
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.library.DrawingsActivity" >/dev/null; settle 8
    shot "r53_drawings_$s"; list_ui "r53_drawings_$s"
    hold_text "Long press to rename" 1300 >/dev/null 2>&1; settle 3
    shot "r53_menu_$s"
    tap_text "=Rename" >/dev/null 2>&1; settle 3
    typing "row053_$s" 0
    done_box
done
rot 0
finish_script
exit 0
