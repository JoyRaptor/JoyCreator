#!/usr/bin/env bash
# STU-5 D10: gapless seek in source time on a clip that is not at 1x. Pure Java, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-gaplessseek.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/compositor/GaplessSeekMap.java \
  tools/jvm-harness/GaplessSeekMapTest.java || exit 1
java -cp "$OUT" GaplessSeekMapTest
