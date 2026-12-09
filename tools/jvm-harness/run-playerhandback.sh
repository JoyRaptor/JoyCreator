#!/usr/bin/env bash
# Studio preview: dropping the gapless engine hands the screen back to the legacy player (source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-playerhandback
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/PlayerViewHandBackTest.java || exit 1
java -cp "$OUT" PlayerViewHandBackTest
