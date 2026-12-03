#!/usr/bin/env bash
# STU-E3: transition pieces carry the outgoing clip's volume curve (pure plan class, no Android).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-transvol
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs:app/src/main/java" \
  tools/jvm-harness/TransitionVolumeTest.java || exit 1
java -cp "$OUT" TransitionVolumeTest
