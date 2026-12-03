#!/usr/bin/env bash
# Auto-markers: loud moments from the audio level. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-loudmoments.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-loudmoments.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/markers/AutoMarkMapper.java \
  app/src/main/java/com/fadcam/ui/faditor/markers/LoudMoments.java \
  tools/jvm-harness/LoudMomentsTest.java || exit 1
java -cp "$OUT" LoudMomentsTest
