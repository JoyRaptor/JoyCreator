# SpriteLab rows 106-114. SIDE = up | side. Sourced by kbd_labs_sprite_up.sh / kbd_labs_sprite_side.sh.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
P=files/faditor/projects/emu-sprite-fx-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
[ "$SIDE" = side ] && rot 1

open_lab() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" --es sprite_editor_project_id emu-sprite-fx-0001 --es sprite_editor_sheet_id emu-stars >/dev/null
    settle 9
    # the launcher in between turns the screen upright again: turn it once the room is in front
    [ "$SIDE" = side ] && { rot 0; rot 1; }
}
# reach <needle>: scroll the bench (bottom half upright, right half sideways) until it shows
reach() {
    if [ "$SIDE" = side ]; then find_down "$1" 1600 850 450 8; else find_down "$1" 540 1850 1500 6; fi
}
# the n of the EditText whose text or hint matches
box_of() {
    dump
    python3 - /tmp/ui.xml "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
n = [e for e in ET.parse(sys.argv[1]).getroot().iter("node") if e.get("class", "").endswith("EditText")]
for i, e in enumerate(n):
    if sys.argv[2].lower() in e.get("text", "").lower():
        print(i)
        break
PY
}

open_lab; shot lab_open; list_ui lab_open 90
judge 106 "$SIDE" 0; close_kbd

open_lab
reach "Cell name"
k=$(box_of "Cell name"); [ -n "$k" ] && judge 107 "$SIDE" "$k" || { echo "107: no cell name box" >> "$OUT/real.txt"; shot r107_nobox; list_ui r107; }
close_kbd

open_lab
reach "＋ tag"; go "＋ tag" && judge 108 "$SIDE" && leave

open_lab
reach "Name many"; go "Name many" && judge 109 "$SIDE" && leave

open_lab
reach "=cols"; go "=cols" && { shot value_open; judge 114 "$SIDE" && leave; }

open_lab
go "Play — preview" 4
shot play; list_ui play 90
reach "Name…"; go "Name…" && judge 110 "$SIDE" && leave
reach "this cell"; go "this cell" 3
reach "Save clip"; go "Save clip" && judge 111 "$SIDE" && {
    close_kbd
    go "=Save" 4
}
go "Clips — animations" 4
shot clips; list_ui clips 90
reach "=clip1" || reach "clip1"
go "clip1" 3
shot clip_picked; list_ui clip_picked 90
reach "Rename / retime"; go "Rename / retime" && judge 112 "$SIDE" && leave

open_lab
go "Out — export" 4
reach "=  SHEETS IN THIS PROJECT"; go "=  SHEETS IN THIS PROJECT" 3
swipe 540 1850 540 1500 400; settle 2
shot out_sheets; list_ui out_sheets 90
if ! reach "=Rename"; then
    go "=Stars" 3 1
    shot sheet_picked; list_ui sheet_picked 90
fi
reach "=Rename"
go "=Rename" && judge 113 "$SIDE" && leave
finish
