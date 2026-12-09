#!/usr/bin/env bash
# W1-P008: the one Studio slider's soft magnets.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-slidermagnets
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/SliderMagnetsTest.java || exit 1
[ -f "$OUT/SliderMagnetsTest.class" ] || { echo "no SliderMagnetsTest class — the compile did not run"; exit 1; }
java -cp "$OUT" SliderMagnetsTest
