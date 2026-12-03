#!/usr/bin/env bash
# Double-tap closes drawers.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-drawertoggle
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/DrawerToggleTest.java || exit 1
[ -f "$OUT/DrawerToggleTest.class" ] || { echo "no DrawerToggleTest class — the compile did not run"; exit 1; }
java -cp "$OUT" DrawerToggleTest
