#!/usr/bin/env bash
# The camera recorder's old body is joined to our own watching (tasks/specs/DETECT_MOTION_HOOK.md): one "if ours is chosen" in
# front of the old rule, which stays as it was. This only reads the source: that the joints are there, not that a take begins
# when something moves (that needs a camera that sees something move).
# Usage:  bash tools/jvm-harness/run-watch-hook.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
B=app/src/main/java/com/fadcam/services/OldCameraWork.java
bad=0
need() { grep -qF -- "$1" "$B" || { echo "FAIL the recorder does not $2"; bad=1; }; }
need 'cc.joycreator.watch.TakeWatch.chosen(this)' 'ask whether our watching is chosen'
need 'new cc.joycreator.watch.TakeWatch(this)' 'make a watcher when a take that waits for movement is armed'
need '.warmUp()' 'warm the watcher up off the camera thread'
need '.look(image, now,' 'hand each picture to the watcher'
need 'private void onOurLook(' 'act on what the watcher says'
need 'private void closeOurWatch()' 'let the watcher go'
need 'new com.fadcam.motion.domain.state.MotionStateMachine(motionPolicy)' 'keep the old rule for when ours is not chosen'
need 'float rawMotionScore = motionDetector.detectScore(image);' 'keep the old look for when ours is not chosen'
grep -q 'OURS_BY_DEFAULT = false' app/src/main/java/cc/joycreator/watch/TakeWatch.java || { echo "FAIL our watching is on without being chosen"; bad=1; }
[ "$bad" = 0 ] && echo "watch hook wiring: ok"
exit "$bad"
