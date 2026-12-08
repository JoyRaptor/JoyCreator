# JoyBrush board pop-ups, rows 44-51. A fresh drawing per orientation; boards are dragged out the way a person does it.
# kbd_brush_chat_boards.sh runs upright; kbd_brush_chat_boards_side.sh sets SIDE=1 and sources this.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"
SIDE=${SIDE:-0}
s=$([ $SIDE = 0 ] && echo up || echo side)

rot $SIDE
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.library.DrawingsActivity" >/dev/null; settle 8
tap_text "New drawing" >/dev/null 2>&1; settle 12
shot "boards_canvas_$s"

if [ $SIDE = 0 ]; then
    R1="330 620 830 1060"; R2="330 1500 830 1800"
else
    R1="700 280 1150 600"; R2="1350 280 1800 600"
fi

place() {   # place <tool row> <x0 y0 x1 y1>
    local row="$1"; shift
    tap_text "Tools — boards" >/dev/null 2>&1; settle 3
    tap_text "=$row" >/dev/null 2>&1 || { shot "no_tool_row"; list_ui no_tool_row; }
    settle 3
    swipe $1 $2 $3 $4 600
    settle 4
}
apply() { close_kbd; tap_text "=Apply" >/dev/null 2>&1; settle 4; }
cancel() { close_kbd; tap_text "=Cancel" >/dev/null 2>&1 || key 4; settle 3; }
# open_ctl <name> <needle>: tap a board control by its hover words
open_ctl() { tap_text "$2" >/dev/null 2>&1 || { say "$1: CONTROL NOT FOUND '$2'"; shot "$1_noctl"; list_ui "$1_noctl"; return 1; }; settle 3; }

# row 50: new Sprite board (name, columns, rows): the lowest field, then the first
place "Sprite board" $R1
shot "r50_form_$s"; list_ui "r50_form_$s"
typing "row050_$s" last
close_kbd
typing "row050first_$s" 0
apply
shot "sprite_board_$s"; list_ui "sprite_board_$s"

# row 46: board name
open_ctl "row046_$s" "Tap to rename" && typing "row046_$s" 0
cancel
# row 44: board size (height is the lower field)
open_ctl "row044_$s" "Width in pixels" && typing "row044_$s" last
cancel
# row 45: a board number setting (Columns)
open_ctl "row045_$s" "=Columns" && typing "row045_$s" 0
cancel
# row 47: cell size
open_ctl "row047_$s" "Cell size in whole pixels" && typing "row047_$s" last
cancel
# row 49: board position (hold the board's tab for its menu)
dump
hold_text "hold for the board menu" 1300; settle 3
shot "r49_menu_$s"
tap_text "=Move…" >/dev/null 2>&1; settle 3
typing "row049_$s" last
cancel

# row 48: frame hold on an Animation board
place "Animation board" $R2
shot "r48_form_$s"
apply
shot "anim_board_$s"; list_ui "anim_board_$s"
hold_text "Add a frame" 1300; settle 3
shot "r48_menu_$s"; list_ui "r48_menu_$s"
tap_text "=Hold…" >/dev/null 2>&1; settle 3
typing "row048_$s" 0
cancel

# row 51: export, A range of frames
tap_text "Add a frame" >/dev/null 2>&1; settle 3
list_ui "r51_board_$s"
tap_text "=Export" >/dev/null 2>&1 || tap_text "Export" >/dev/null 2>&1; settle 4
shot "r51_sheet_$s"; list_ui "r51_sheet_$s"
tap_text "range of frames" >/dev/null 2>&1; settle 4
shot "r51_range_$s"; list_ui "r51_range_$s"
typing "row051_$s" last
cancel

rot 0
finish_script
exit 0
