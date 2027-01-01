#!/usr/bin/env bash
# OneIconTest: the app stands under its own icon only; the old ways in are off and look like it (FR1-appicons). Reads the sources.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-oneicon
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/OneIconTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" OneIconTest
