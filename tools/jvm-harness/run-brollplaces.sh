#!/usr/bin/env bash
# SH1-d (2026-12-10): Joybot's B-roll bucket with and without all-files access (Play build). The REAL BRollPlaces.
# Usage:  bash tools/jvm-harness/run-brollplaces.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-brollplaces.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/ai/BRollPlaces.java \
  tools/jvm-harness/brollplaces/BRollPlacesTest.java || exit 1
java -cp "$OUT" BRollPlacesTest
