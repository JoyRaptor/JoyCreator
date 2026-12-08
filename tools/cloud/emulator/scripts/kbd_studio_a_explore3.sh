# Captions drawer, transcript panel, title drawer, export sheet, solid colour, sound "Move" tab.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
seed
fresh 0; tool tool_captions; look cap_style
go "Fit" 3; look cap_fit
fresh 0; tool tool_transcript; settle 4; look transcript
fresh 0; tl_hold text; look text_drawer
fresh 0; tl_double sound; go "=Move" 3; look sound_move
fresh 0; tool tool_add_asset; go "Solid colour" 3; look solid
# Export measures loudness with a library this x86 emulator does not have (it crashes), unless the first sound
# cannot be read: so for the export rows the project's sound file is taken away.
fresh 0; adb shell am force-stop "$PKG"; adb shell "run-as $PKG rm files/faditor/projects/$PID_KBD/tone.wav"
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 10
tap_text "=OK"; settle 2
tap_text "=Done"; settle 2
go "btn_export" 5; look export_sheet
if [ -n "$(box_point 0)" ]; then swipe 540 1700 540 600 800; settle 2; look export_sheet_2; fi
