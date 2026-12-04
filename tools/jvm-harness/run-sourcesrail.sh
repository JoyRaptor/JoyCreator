#!/usr/bin/env bash
# SourcesRailTest: SpriteLab Sources rail (grey out / restore / range select), off device.
# Usage: bash tools/jvm-harness/run-sourcesrail.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sourcesrail
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  -sourcepath "tools/jvm-harness/stubs:app/src/main/java" \
  tools/jvm-harness/SourcesRailTest.java || exit 1
java -cp "$OUT" SourcesRailTest
