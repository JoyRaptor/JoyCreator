# UX-GRP-c: how long the pile's list stays up after a choice, against the same change of title made on the timeline.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-push
seed_project $P "TEST push" "$(pick_timeline 0 pile)"
burst() { local i t0=$(date +%s%N); for i in 1 2 3 4 5 6 7 8; do echo "$1 $i at $((($(date +%s%N) - t0) / 1000000)) ms"; shot "$1_$i"; done; }
frames() { adb logcat -d | grep -E "Skipped|Davey" | grep -oE "[0-9:.]{12}.*(Skipped [0-9]+ frames|duration=[0-9]+ms)" | cut -c1-120 | sed "s/^/$1: /" | tail -12; }
for round in 1 2; do
    park $P
    read -r VL VT VR VB <<< "$(bounds player_container)"
    CX=$(((VL + VR) / 2)); TY=$((VT + (VB - VT) * 30 / 100))
    # the pile: TWO is chosen by the tap, then UNDER from the list (its row: 28 dp right of the finger, second of three)
    tap $CX $TY; sleep 1; tap $((CX + 115)) $TY; settle 3; shot list_$round
    adb logcat -c; tap $((CX + 230)) $((TY + 122)); burst pile_$round; frames pile_$round
    # the timeline: TWO, then UNDER one row below it, tapped where no picture lies
    park $P
    tap $CX 1692; settle 4; adb logcat -c; tap $CX 1766; burst rows_$round; frames rows_$round
done
no_crash
echo "script done"
