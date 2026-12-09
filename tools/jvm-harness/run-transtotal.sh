#!/usr/bin/env bash
# Studio: transition edits refresh the total length (STU-1o, source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-transtotal
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/TransitionTotalTest.java || exit 1
java -cp "$OUT" TransitionTotalTest
