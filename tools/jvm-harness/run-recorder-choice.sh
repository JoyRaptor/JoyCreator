#!/usr/bin/env bash
# Every take test says which recorder it films with. Somebody who never touched the tick gets the old recorder, so a test
# that starts a take without choosing would quietly test the old one. A take test goes through TakeRig or TakeTrouble
# (which choose ours and check it afterwards) or holds a RecorderChoice of its own.
cd "$(dirname "$0")/../.." || exit 2
bad=0; seen=0
for f in app/src/androidTest/java/com/fadcam/services/*Test.java app/src/androidTest/java/com/fadcam/media/*Test.java app/src/androidTest/java/com/fadcam/opengl/*Test.java; do
    [ -f "$f" ] || continue
    grep -Eq 'INTENT_ACTION_START_(RECORDING|DUAL_RECORDING)|INTENT_ACTION_START_SCREEN|\.(camera|screen)\(true\)|\.go\((true|false|camera), true\)|CameraFilm\.make|ScreenFilm\.make|FilmPainter\.make|FilmFile\.' "$f" || continue
    seen=$((seen + 1))
    if grep -Eq 'TakeRig|TakeTrouble|RecorderChoice' "$f"; then echo "ok   $(basename "$f")"; else echo "FAIL $(basename "$f") starts a take and does not say with which recorder"; bad=$((bad + 1)); fi
done
echo "recorder-choice: $seen take tests looked at, $bad without a choice"
[ "$seen" -ge 15 ] || { echo "FAIL fewer take tests found than there are: the check is looking in the wrong place"; exit 1; }
[ "$bad" -eq 0 ]