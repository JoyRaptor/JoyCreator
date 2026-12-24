# Studio edge hunt, a toddler: random taps, holds, swipes, Backs and turns in the editor. Same seeds every run.
. "$HERE_LIB/lib_edge_studio.sh"
through_intro; settle 2
media
proj TEST-mash '{"clips":[c("wide",4000,0),c("tall",3000,1)],"textOverlays":[t(1,"HELLO",0.3),t(2,"WORLD",0.6)]}'
adb shell settings put system accelerometer_rotation 0
adb logcat -c; C0=0; A0=0
for seed in 11 22 33 44 55 66; do
    open_studio TEST-mash
    adb shell "RANDOM=$seed; i=0; while [ \$i -lt 120 ]; do r=\$((RANDOM % 20)); x=\$((RANDOM % 1080)); y=\$((70 + RANDOM % 1960)); if [ \$r = 0 ]; then input keyevent 4; elif [ \$r = 1 ]; then input swipe \$x \$y \$x \$y 700; elif [ \$r = 2 ]; then input swipe \$x \$y \$((RANDOM % 1080)) \$((70 + RANDOM % 1960)) 120; elif [ \$r = 3 ] && [ \$((RANDOM % 3)) = 0 ]; then settings put system user_rotation \$((RANDOM % 2)); else input tap \$x \$y; fi; i=\$((i + 1)); done" >/dev/null 2>&1
    settle 3; see mash_$seed; calm "mashing, seed $seed"
    adb shell settings put system user_rotation 0; settle 3; see mash_${seed}_upright; calm "turning upright after seed $seed"
done
open_studio TEST-mash; see mash_reopen; calm "reopening after the mashing"
project_json TEST-mash | python3 -c "import sys,json; t=json.load(sys.stdin)['timeline']; print('project still reads:', len(t['clips']), 'clips')" || say "FAULT the project is unreadable after mashing"
