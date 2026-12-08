# Avatar room: the Set up and Arrange cards of a part, and the scene side.
SIDE=up
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null
settle 18
scrolls() {   # scrolls <name> : list the card, swipe the panel up, list again
    local i
    for i in 1 2 3 4 5; do
        shot "$1_$i"; list_ui "$1_$i" 100
        swipe 540 1950 540 1450 500; settle 2
    done
}
go "=Set up" 5
shot setup_nopart; list_ui setup_nopart 100
go "Every layer of the file" 4; shot layers; list_ui layers 80
go "Head" 4
shot head; list_ui head 80
go "=Set up" 4
scrolls setup_head
go "=Arrange" 5
go "The stance" 4
scrolls arrange_head
go "=Perform" 4
go "The director" 6
shot chair; list_ui chair 80
finish
