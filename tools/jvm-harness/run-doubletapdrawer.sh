#!/usr/bin/env bash
# W1-P009: a second double-tap on the picture closes the drawer the first one opened.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-doubletapdrawer
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/DoubleTapDrawerTest.java || exit 1
[ -f "$OUT/DoubleTapDrawerTest.class" ] || { echo "no DoubleTapDrawerTest class — the compile did not run"; exit 1; }
java -cp "$OUT" DoubleTapDrawerTest
