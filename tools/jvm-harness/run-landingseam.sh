#!/usr/bin/env bash
# W1-P022: trims and moves land with the same seam as a dropped clip.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-landingseam
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/LandingSeamTest.java || exit 1
[ -f "$OUT/LandingSeamTest.class" ] || { echo "no LandingSeamTest class — the compile did not run"; exit 1; }
java -cp "$OUT" LandingSeamTest
