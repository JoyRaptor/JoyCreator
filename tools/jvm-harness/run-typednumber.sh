#!/usr/bin/env bash
# TypedNumber: "0,5", Arabic digits and a real minus in a number box; no box is read by Java's own reader.
#
#   bash tools/jvm-harness/run-typednumber.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-typednumber
rm -rf "$OUT"; mkdir -p "$OUT"

# @argfile, not a bare -cp — MSYS mangles a semicolon classpath silently (see run-textstyle.sh).
ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s"\n' "$OUT" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/TypedNumberTest.java || exit 1

# Positive control on the COMPILE: an empty out dir means the command never ran, which a grep
# for "error:" would report as success (run-matte.sh was bitten by exactly this).
[ -f "$OUT/TypedNumberTest.class" ] || { echo "no class file — the compile did not run"; exit 1; }

java -Dfile.encoding=UTF-8 @"$RUNARGS" TypedNumberTest
