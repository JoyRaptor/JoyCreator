#!/usr/bin/env bash
# Chapter regions made from marks. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-chapters.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-chapters.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/markers/MarkerWorkspace.java \
  app/src/main/java/com/fadcam/ui/faditor/markers/ChapterRegions.java \
  tools/jvm-harness/ChapterRegionsTest.java || exit 1
java -cp "$OUT" ChapterRegionsTest
