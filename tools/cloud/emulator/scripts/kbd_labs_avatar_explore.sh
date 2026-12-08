# Explore the Avatar room: its first screen, the menu, the export sheet, and the cards.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null
settle 18
shot room; list_ui room 100
tap_text "Menu" >/dev/null 2>&1; settle 5; shot menu; list_ui menu 60
key 4; settle 3
for s in Body Parts Look Shape Layers Perform Scene Arrange; do
    tap_text "=$s" >/dev/null 2>&1 || continue
    settle 5; shot "sec_$s"; list_ui "sec_$s" 80
done
finish
