#!/usr/bin/env bash
# Studio: the player's duration correction changes the clip the player loaded, not the one under the playhead (STU-5a).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-durationcorrection
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/DurationCorrectionTargetTest.java || exit 1
java -cp "$OUT" DurationCorrectionTargetTest
