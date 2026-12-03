#!/usr/bin/env bash
# Library (and other overlay) door: tap decision per state. Usage: bash tools/jvm-harness/run-overlayopen.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-overlayopen
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/OverlayOpenPlan.java \
  tools/jvm-harness/OverlayOpenPlanTest.java || exit 1
java -cp "$OUT" OverlayOpenPlanTest
