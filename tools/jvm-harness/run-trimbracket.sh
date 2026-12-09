#!/usr/bin/env bash
# Studio timeline: a trim-handle drag is measured from the clip's pre-drag points (source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-trimbracket
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/TrimBracketTest.java || exit 1
java -cp "$OUT" TrimBracketTest
