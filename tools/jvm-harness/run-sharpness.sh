#!/usr/bin/env bash
# SharpnessTest - HOV-visualstill: how sharp a live look is drawn when its frames run long.
# Usage:  bash tools/jvm-harness/run-sharpness.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sharpness
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/vislab/view/Sharpness.java app/src/main/java/com/fadcam/vislab/gl/TickPlan.java tools/jvm-harness/SharpnessTest.java || exit 1
java -cp "$OUT" com.fadcam.vislab.view.SharpnessTest || exit 1
