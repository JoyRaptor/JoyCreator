#!/usr/bin/env bash
# Motion blur on footage when storage is slow: may the preview use a result before its cache file is flushed?
# It must: a result is usable as soon as it is worked out, and a frame's second result does not wait for the first one's file.
# Usage: bash tools/jvm-harness/run-flow-ready.sh
set -eu
cd "$(dirname "$0")/../.."
rm -rf tools/jvm-harness/out-flow-ready; mkdir -p tools/jvm-harness/out-flow-ready
javac -nowarn -encoding UTF-8 -d tools/jvm-harness/out-flow-ready \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/VelocityPack.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/MotionFrameCadence.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/PreviewMotionClock.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/flow/*.java \
  tools/jvm-harness/motion/flow-ready/*.java
java -cp tools/jvm-harness/out-flow-ready com.fadcam.ui.faditor.motion.flow.FlowReadyTest
# Used first, stored behind: never a half-written result, the same picture either way, no thread left after a close.
java -cp tools/jvm-harness/out-flow-ready com.fadcam.ui.faditor.motion.flow.FlowStoreBehindTest
# The results that wait to be stored stay few, however slow the storage.
java -Xmx256m -cp tools/jvm-harness/out-flow-ready com.fadcam.ui.faditor.motion.flow.FlowStoreBoundTest
