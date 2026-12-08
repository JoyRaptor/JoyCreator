# The deeper screens: captions drawer, transcript panel, text drawer, sound drawer, add sheet, export sheet.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
seed
fresh 0; tool tool_captions; look cap_style
go "=Fit" 3; look cap_fit
fresh 0; tool tool_transcript; settle 4; look transcript
fresh 0; tl_double text; look text_drawer
fresh 0; tl_double sound; look sound_drawer
fresh 0; tool tool_add_asset; look add_sheet
# Export measures loudness with a library this x86 emulator does not have (it crashes), unless the first sound
# cannot be read: so for the export rows the project's sound file is taken away.
fresh 0; adb shell am force-stop "$PKG"; adb shell "run-as $PKG rm files/faditor/projects/$PID_KBD/tone.wav"
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 10
look export_missing
tap_text "=OK"; settle 2
go "btn_export" 5; look export_sheet
