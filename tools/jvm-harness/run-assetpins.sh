#!/usr/bin/env bash
# W1-P024: pinned folders and files in Studio's media browser.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-assetpins
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/AssetPinsTest.java || exit 1
[ -f "$OUT/AssetPinsTest.class" ] || { echo "no AssetPinsTest class — the compile did not run"; exit 1; }
java -cp "$OUT" AssetPinsTest
