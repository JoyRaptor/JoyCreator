#!/usr/bin/env bash
# PreviewDrawPacerTest (STU-6a): the live effect preview draws once per decoder frame while
# playing, and a state change while paused still draws at once. Pure Java, no classpath.
# Usage:  bash tools/jvm-harness/run-drawpacer.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-drawpacer
rm -rf tools/jvm-harness/out-drawpacer; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/compositor/PreviewDrawPacer.java \
  tools/jvm-harness/drawpacer/com/fadcam/ui/faditor/compositor/PreviewDrawPacerProbe.java \
  tools/jvm-harness/PreviewDrawPacerTest.java || exit 1
java -cp "$OUT" PreviewDrawPacerTest
