#!/usr/bin/env bash
# SplitPointTest: STU-5c (code review D9), a split of a sped clip keeps the clip's timeline length.
#   bash tools/jvm-harness/run-splitpoint.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-splitpoint
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/SplitPoint.java \
  tools/jvm-harness/SplitPointTest.java || exit 1
[ -f "$OUT/SplitPointTest.class" ] || { echo "no SplitPointTest class — the compile did not run"; exit 1; }
java -cp "$OUT" SplitPointTest
