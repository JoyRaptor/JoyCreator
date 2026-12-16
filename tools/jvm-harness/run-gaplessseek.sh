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
# STU-8e: the planted old engine sum (timeline start + source local) must fail the round trip.
if java -cp "$OUT" GaplessSeekMapTest --old-sum >/dev/null; then echo "FAIL negative control: the old sum passed"; exit 1; fi
echo "Negative control rejected (--old-sum)"
java -cp "$OUT" GaplessSeekMapTest
