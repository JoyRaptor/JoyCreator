#!/usr/bin/env bash
# The old watching and deciding (FadCam's, the app's real classes) and ours on the same drawn pictures, against what is really in
# them; every difference is written down in the test and must stay as written (FR1-d3). Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-watcholdnew.sh [folder of *.looks made from real films, kept outside the repository]
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-watcholdnew.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
W=app/src/main/java/cc/joycreator/watch
M=app/src/main/java/com/fadcam/motion/domain
T=tools/jvm-harness/watch
javac -nowarn -encoding UTF-8 -d "$OUT" $T/stubs/android/media/Image.java \
  $W/Movement.java $W/StartStop.java $W/Thing.java $W/Watcher.java \
  $M/detector/MotionDetector.java $M/detector/MotionDebugInfoProvider.java $M/detector/FrameDiffMotionDetector.java \
  $M/model/MotionSettings.java $M/model/MotionSignal.java $M/model/MotionTriggerMode.java \
  $M/state/MotionSessionState.java $M/state/MotionStateMachine.java $M/policy/MotionPolicy.java \
  app/src/androidTest/java/cc/joycreator/watch/WatchScenes.java app/src/androidTest/java/cc/joycreator/watch/OldGlue.java $T/OldNewTest.java || exit 1
java -cp "$OUT" OldNewTest "$@"
