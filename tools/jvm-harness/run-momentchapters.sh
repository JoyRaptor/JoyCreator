#!/usr/bin/env bash
# Auto-markers: busy stretches of moments become chapter regions. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-momentchapters.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-momentchapters.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/markers/AutoMarkMapper.java \
  app/src/main/java/com/fadcam/ui/faditor/markers/MomentChapters.java \
  tools/jvm-harness/MomentChaptersTest.java || exit 1
java -cp "$OUT" MomentChaptersTest
