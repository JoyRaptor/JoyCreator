#!/usr/bin/env bash
# PeakLineTest: STU-tapeclip, where a sound is over the ceiling and how high a band stands when the tape follows the volume.
#   bash tools/jvm-harness/run-tapeclip.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tapeclip
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/tape/PeakLine.java tools/jvm-harness/PeakLineTest.java || exit 1
java -cp "$OUT" PeakLineTest
