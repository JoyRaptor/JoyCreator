#!/usr/bin/env bash
# Job 20 time scrubber.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-timemove
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/TimeMoveTest.java || exit 1
[ -f "$OUT/TimeMoveTest.class" ] || { echo "no TimeMoveTest class — the compile did not run"; exit 1; }
java -cp "$OUT" TimeMoveTest
