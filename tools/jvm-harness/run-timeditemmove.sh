#!/usr/bin/env bash
# Audit 11: move any object in time.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-timeditemmove
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/TimedItemMoveTest.java || exit 1
[ -f "$OUT/TimedItemMoveTest.class" ] || { echo "no TimedItemMoveTest class — the compile did not run"; exit 1; }
java -cp "$OUT" TimedItemMoveTest
