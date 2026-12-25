#!/usr/bin/env bash
# Motion- or sound-triggered capture (SHELL-51): the REAL SoundTrigger over the start and stop rule, and the
# wiring that offers it on the Capture screen and drives the camera recorder. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-capture-trigger.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-capturetrigger.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
M=app/src/main/java/com/fadcam/motion/domain W=app/src/main/java/cc/joycreator/watch
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $W/StartStop.java $W/Watcher.java $W/Movement.java $W/Thing.java \
  $M/trigger/CaptureTrigger.java $M/trigger/SoundTrigger.java \
  tools/jvm-harness/capturetrigger/CaptureTriggerTest.java || exit 1
java -cp "$OUT" CaptureTriggerTest || exit 1
bad=0
need() { grep -q "$2" "$1" || { echo "FAIL $1 does not $3"; bad=1; }; }
need app/src/main/java/com/fadcam/ui/HomeFragment.java 'CaptureTriggerRow.attach(' 'offer the choice on the Capture screen'
need app/src/main/java/com/fadcam/opengl/GLRecordingPipeline.java 'soundListener' 'keep listening while paused'
need app/src/main/java/com/fadcam/services/RecordingService.java 'new com.fadcam.motion.domain.trigger.SoundTrigger(' 'listen for sound'
[ "$bad" = 0 ] && echo "capture trigger wiring: ok"
exit "$bad"
