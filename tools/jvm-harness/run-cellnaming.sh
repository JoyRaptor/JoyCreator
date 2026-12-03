#!/usr/bin/env bash
# CellNamingTest: SpriteLab "Name from clips" and "Copy names to other sheets", off device.
# Usage: bash tools/jvm-harness/run-cellnaming.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the gradle cache"; exit 1; }
SEP=:; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
OUT=tools/jvm-harness/out-cellnaming
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$GSON" \
  -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/CellNamingTest.java || exit 1
java -cp "$OUT${SEP}$GSON" CellNamingTest
