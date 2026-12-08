#!/usr/bin/env bash
# Studio editor: Back and the export screen's back arrow always lead somewhere (source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-studioback
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/StudioBackTest.java || exit 1
java -cp "$OUT" StudioBackTest
