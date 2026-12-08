# Avatar room: the cards of the head part (layer list closed again), the All fours stance, and a new scene.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro
open_room() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null
    settle 15
}
scrolls() {   # scrolls <name> <times>
    local i
    for i in $(seq 1 "$2"); do
        shot "$1_$i"
        dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | sed -n '14,80p' > "$OUT/list_$1_$i.txt"
        echo "--- $1_$i"; cat "$OUT/list_$1_$i.txt"
        swipe 540 2000 540 1550 600; settle 2
    done
}
open_room
go "=Set up" 5
go "Every layer of the file" 4; go "=HEAD" 4; go "Every layer of the file" 4
scrolls setup_head 8
open_room
go "=Arrange" 5
go "The stance" 4
scrolls stance 4
open_room
go "Menu: your characters" 5; go "Create new scene" 5
shot newscene; list_ui newscene 60
finish
