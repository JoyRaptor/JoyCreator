#!/usr/bin/env bash
# The film on screen before the filmstrip on a full video chip.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-videochip
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/VideoChipTest.java || exit 1
[ -f "$OUT/VideoChipTest.class" ] || { echo "no VideoChipTest class — the compile did not run"; exit 1; }
java -cp "$OUT" VideoChipTest
