#!/usr/bin/env bash
# W1-P007: an FX knob baked to follow an object's movement or size.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-knobfollow
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/KnobFollowTest.java || exit 1
[ -f "$OUT/KnobFollowTest.class" ] || { echo "no KnobFollowTest class — the compile did not run"; exit 1; }
java -cp "$OUT" KnobFollowTest
