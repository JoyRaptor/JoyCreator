#!/usr/bin/env bash
# STU-1o: adding, removing or changing a transition (and undo/redo of it) refreshes the editor's total.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-transtotal
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/TransitionTotalTest.java || exit 1
java -cp "$OUT" TransitionTotalTest
