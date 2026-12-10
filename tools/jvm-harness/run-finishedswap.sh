#!/usr/bin/env bash
# FinishedFrameSwapTest (STU-6a round 2): the live effect preview hands the TextureView only
# frames the GPU has finished (glFinish before eglSwapBuffers). Pure Java, no classpath.
# Usage:  bash tools/jvm-harness/run-finishedswap.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-finishedswap
rm -rf tools/jvm-harness/out-finishedswap; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/compositor/FinishedFrameSwap.java \
  tools/jvm-harness/finishedswap/com/fadcam/ui/faditor/compositor/FinishedFrameSwapProbe.java \
  tools/jvm-harness/FinishedFrameSwapTest.java || exit 1
java -cp "$OUT" FinishedFrameSwapTest
