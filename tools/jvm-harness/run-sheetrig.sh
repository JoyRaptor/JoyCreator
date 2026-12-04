#!/usr/bin/env bash
# SheetRigTest: SpriteLab Build a rig from a sheet, off device.
# Usage: bash tools/jvm-harness/run-sheetrig.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=${GSON_JAR:-$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1)}
[ -n "$GSON" ] || { echo "no gson jar in the gradle cache"; exit 1; }
SEP=:; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
OUT=tools/jvm-harness/out-sheetrig
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$GSON" \
  -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/SheetRigTest.java || exit 1
java -cp "$OUT${SEP}$GSON" SheetRigTest
