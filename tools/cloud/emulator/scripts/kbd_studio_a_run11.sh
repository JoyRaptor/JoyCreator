# Shadow direction number (13), then the object menu's time readout sideways (19).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0 1" 13
xf_seed
ROT=1
fresh 1; shot xf_before_side
# sideways the lanes sit elsewhere: picture the timeline, then try the cross-fade pill and the title
adb shell input tap 1388 786; settle 3; shot xf_open_side
adb shell input tap 1300 300; settle 3; shot xf_retarget_side
if go "Type a time to jump" 3; then typing row19_side; else note "row19_side: ROUTE STOPPED"; look row19_side_stopped; fi
cat "$OUT/real.txt"
