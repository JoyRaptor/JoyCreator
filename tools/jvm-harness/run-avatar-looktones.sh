#!/usr/bin/env bash
# LookTonesTest (AVA-j2): a look's card shows its colour sets (Tone.stopsOn + Tone.recolour on Topps's real Coral). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-looktones.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=${LOOKTONES_OUT:-tools/jvm-harness/out-avatar-looktones}
TONE=${LOOKTONES_TONE:-app/src/main/java/cc/joycreator/avatar/file/Tone.java}
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  "$TONE" tools/jvm-harness/LookTonesTest.java || exit 2
java -Djava.awt.headless=true -cp "$OUT" LookTonesTest
