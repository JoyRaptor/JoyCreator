#!/usr/bin/env bash
# ExportWorkSizeTest (STU-6a round 3): the export's effect chain works at the full frame size and
# never reads the preview's playback size. Pure Java, reads sources.
# Usage:  bash tools/jvm-harness/run-exportsize.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-exportsize
rm -rf tools/jvm-harness/out-exportsize; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/ExportWorkSizeTest.java || exit 1
java -cp "$OUT" ExportWorkSizeTest
