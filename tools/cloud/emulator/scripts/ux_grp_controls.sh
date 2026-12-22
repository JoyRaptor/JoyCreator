# UX-GRP comparisons that need nothing of UX-GRP, so they run on an older build too: does the film go black when one
# clip is moved on the picture the ordinary way, and how long does choosing a title take on the timeline?
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-push
seed_project $P "TEST push" "$(pick_timeline 0 pile)"
burst() { local i t0=$(date +%s%N); for i in 1 2 3 4 5 6; do echo "$1 $i at $((($(date +%s%N) - t0) / 1000000)) ms"; shot "$1_$i"; done; }
frames() { adb logcat -d | grep -E "Skipped|Davey|live FX preview engaged" | cut -c1-160 | sed "s/^/$1: /" | tail -12; }
park $P
read -r VL VT VR VB <<< "$(bounds player_container)"
CX=$(((VL + VR) / 2)); FY=$((VT + (VB - VT) * 80 / 100))

# 1. one clip, chosen on the timeline and dragged on the picture by one finger
echo "before: $(places $P)"
tap "$X_B" "$FILM_Y"; settle 3; shot film_chosen
adb logcat -c; adb shell input swipe $CX $FY $((CX + 90)) $((FY - 70)) 1500 & burst film; wait; settle 3; shot film_done
frames film; echo "after: $(places $P)"

# 2. TWO, then UNDER one row below it, each tapped on its bar beside the playhead
park $P
tap $((CX + 50)) $((TT + 186)); settle 4; shot rows_two
adb logcat -c; tap $((CX + 50)) $((TT + 261)); burst rows; frames rows
no_crash
echo "script done"
