#!/usr/bin/env bash
# P108 (2026-12-10): find my work by describing it. The REAL WorkSearch (reads a description into words, a length, a
# time and a count; ranks Library items by name, transcript, length, time and kind). Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-worksearch.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-worksearch.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/ai/joybot/WorkSearch.java \
  tools/jvm-harness/worksearch/WorkSearchTest.java || exit 1
java -cp "$OUT" WorkSearchTest
