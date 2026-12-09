# One screenshot pass per room for ICON-1, ART-1, PREVIEW-1, STYLE-1, UI-JBRAND and UI-TOPBAR: lobby, Studio (upright,
# sideways, pickers), JoyBrush (tools, shelf, Joybot panel), VisLab strip, Avatar tabs, TextLab, SpriteLab, Library.
. "$HERE_LIB/lib_app.sh"
start_room() { local a="$1"; shift; adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1; settle 10; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
stop() { adb shell am force-stop "$PKG"; settle 2; }

through_intro
settle 4
adb shell settings put system accelerometer_rotation 0
shot lobby; swipe 900 700 150 700 350; settle 3; shot lobby_next; swipe 900 700 150 700 350; settle 3; shot lobby_third
swipe 540 1700 540 600 400; settle 3; shot lobby_lower
stop

launch_app; settle 10; tap_text "demo project" >/dev/null 2>&1; settle 18; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; key KEYCODE_BACK; settle 2; done
shot studio_upright; list studio_upright 50
adb shell settings put system user_rotation 1; settle 7; shot studio_sideways; list studio_sideways 50
adb shell settings put system user_rotation 0; settle 6
for tool in "Add" "Effects" "Text" "Transition" "Filter" "Sprite"; do
    if tap_text "=$tool" >/dev/null 2>&1; then settle 4; shot "studio_$tool"; list "studio_$tool" 30; key KEYCODE_BACK; settle 3; else echo "no tool $tool"; fi
done
stop

start_room cc.joycreator.joybrush.android.JoyBrushActivity
shot jb_canvas; list jb_canvas
tap_text "tap again for the brushes" >/dev/null 2>&1; settle 3; shot jb_shelf
for cat in "Pencils" "Inks & pens" "Watercolour" "Oils" "Unibrush"; do tap_text "=$cat" >/dev/null 2>&1; settle 2; shot "jb_shelf_$(echo "$cat" | tr -c 'A-Za-z' _)"; done
key KEYCODE_BACK; settle 2
tap_text "Joybot" >/dev/null 2>&1; settle 3; shot jb_panel
key KEYCODE_BACK; settle 2
stop

start_room com.fadcam.vislab.room.VisLabActivity --ez vislab_still true
shot vislab; list vislab
for t in "Looks" "Layers" "Parts" "Colour"; do tap_text "=$t" >/dev/null 2>&1 && { settle 3; shot "vislab_$t"; }; done
stop

start_room cc.joycreator.avatar.AvatarRoomActivity
shot avatar; list avatar
tap_text "demo" >/dev/null 2>&1; settle 6; shot avatar_in; list avatar_in
for t in "Build" "Pins" "Face" "Perform" "Look" "Scene"; do tap_text "=$t" >/dev/null 2>&1 && { settle 4; shot "avatar_$t"; }; done
stop

start_room cc.joycreator.textlab.TextLabActivity; shot textlab; stop
start_room com.fadcam.MainActivity --es open_overlay library; shot library; stop
start_room com.fadcam.MainActivity --es open_overlay settings; shot settings; swipe 540 1700 540 600 400; settle 3; shot settings_lower; stop
start_room com.fadcam.MainActivity --ei navigate_to_tab 0; shot capture; list capture; stop
adb shell settings put system user_rotation 0
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
