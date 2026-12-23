#!/usr/bin/env bash
# Hover names for colour swatches (ColorNames). Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-colornames.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-colornames.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/ui/ColorNames.java \
  tools/jvm-harness/ColorNamesTest.java || exit 1
java -cp "$OUT" ColorNamesTest
