#!/usr/bin/env bash
# W1-P006: the rules for recutting a sound clip (RECUT_AUDIO_CLIP).
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-audiorecut
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
javac @"$ARGS" tools/jvm-harness/AudioRecutTest.java || exit 1
[ -f "$OUT/AudioRecutTest.class" ] || { echo "no AudioRecutTest class — the compile did not run"; exit 1; }
java -cp "$OUT" AudioRecutTest
