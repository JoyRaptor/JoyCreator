# Where does the name card of row 24 go when the keyboard opens (upright), twice over, in time steps.
# Then the sideways ways that stopped: effect look (23), sound move (20), transcript panel (14-16, 34).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
for n in 1 2; do
    ROT=0; fresh 0
    r24; shot r24_${n}_open
    adb shell input tap 540 1779; settle 1; shot r24_${n}_1s
    settle 5; shot r24_${n}_6s
    note "r24_$n $(kbd_state)"
    adb shell dumpsys window windows > "$OUT/windows_r24_$n.txt"
    adb shell input text ZZ; settle 3; shot r24_${n}_typed
    adb shell input keyevent 4; settle 3; shot r24_${n}_kbdclosed
done
ROT=1; fresh 1; tool tool_adjustment; shot r23_side_after_tool; list_ui r23_side_after_tool
ROT=1; fresh 1; tool tool_move; shot r20_side_move_tool
if has "Type a time"; then go "Type a time" 3 && typing row20_side; else list_ui r20_side_move_tool; fi
ROT=1; fresh 1; tool tool_transcript; settle 3; shot tx_side_open
adb shell input tap 2170 160; settle 3; shot tx_side_bigger; list_ui tx_side_bigger
cat "$OUT/real.txt"
