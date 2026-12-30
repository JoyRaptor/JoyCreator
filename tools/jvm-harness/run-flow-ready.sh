#!/usr/bin/env bash
# Motion blur on footage when storage is slow: may the preview use a result before its cache file is flushed?
# Green while the fault it found is there: it prints "KNOWN FAULT, still there: ..." and passes. The day it is mended the
# check fails with "mended: turn this check round", so whoever mends it turns the check from known() back to is().
# Usage: bash tools/jvm-harness/run-flow-ready.sh
set -eu
cd "$(dirname "$0")/../.."
rm -rf tools/jvm-harness/out-flow-ready; mkdir -p tools/jvm-harness/out-flow-ready
javac -nowarn -encoding UTF-8 -d tools/jvm-harness/out-flow-ready \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/VelocityPack.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/MotionFrameCadence.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/PreviewMotionClock.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/flow/*.java \
  tools/jvm-harness/motion/flow-ready/FlowReadyTest.java
java -cp tools/jvm-harness/out-flow-ready com.fadcam.ui.faditor.motion.flow.FlowReadyTest
