#!/usr/bin/env bash
# A transition is easy to hit and never covers a whole clip.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-transitiontouch
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/TransitionTouchTest.java || exit 1
[ -f "$OUT/TransitionTouchTest.class" ] || { echo "no TransitionTouchTest class — the compile did not run"; exit 1; }
java -cp "$OUT" TransitionTouchTest
