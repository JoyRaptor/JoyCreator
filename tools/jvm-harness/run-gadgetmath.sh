#!/usr/bin/env bash
# GadgetMathTest (P090): compass wrap-round and camera heading, level angles, sound dB, metal finder. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-gadgetmath
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/gadgets/HeadingMath.java \
  app/src/main/java/com/fadcam/gadgets/LevelMath.java \
  app/src/main/java/com/fadcam/gadgets/SoundLevel.java \
  app/src/main/java/com/fadcam/gadgets/FieldMath.java \
  tools/jvm-harness/GadgetMathTest.java || exit 1
java -cp "$OUT" GadgetMathTest
