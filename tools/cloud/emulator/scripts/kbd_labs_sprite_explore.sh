# Explore SpriteLab on a seeded project (the sprite_fx asset: one 4x4 sheet): what each section shows.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
P=files/faditor/projects/emu-sprite-fx-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" --es sprite_editor_project_id emu-sprite-fx-0001 --es sprite_editor_sheet_id emu-stars >/dev/null
settle 10
shot open; list_ui open 80
for s in Slice Align Play Clips Out Sequence; do
    tap_text "$s" >/dev/null 2>&1 || continue
    settle 3; shot "sec_$s"; list_ui "sec_$s" 90
done
finish
