#!/usr/bin/env bash
# Studio transitions: Push/Wipe Up enter at the bottom, Down at the top (GL y grows upwards; shader checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-transdirection
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/TransitionDirectionTest.java || exit 1
java -cp "$OUT" TransitionDirectionTest
