#!/usr/bin/env bash
# The transform box and bend net of a FLIPPED sprite or title sit on the drawn picture (owner 10-15,
# "the sprite warp net looks detached"). See FlippedHandlesTest.java.
# Usage:  bash tools/jvm-harness/run-flipped-handles.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-flipped-handles
rm -rf "$OUT"; mkdir -p "$OUT"

# The three real files are named; the stubs stand in for the Android views they touch.
SEP=':'; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
SRC="tools/jvm-harness/stubs-affine${SEP}tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "$SRC" tools/jvm-harness/FlippedHandlesTest.java || exit 1
[ -f "$OUT/FlippedHandlesTest.class" ] || { echo "no class file - the compile did not run"; exit 1; }

java -cp "$OUT" FlippedHandlesTest
