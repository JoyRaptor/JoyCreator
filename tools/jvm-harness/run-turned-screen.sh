#!/usr/bin/env bash
# FadRec: a screen turning mid-recording is captured at full size, laid sideways, and a mostly-sideways file is tagged
# to play upright (pure Java).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-turnedscreen
rm -rf "$OUT"; mkdir -p "$OUT"
for F in app/src/main/java/com/fadcam/fadrec/TurnedScreen.java app/src/main/java/com/fadcam/fadrec/Mp4Rotation.java; do
  if grep -n "^import android\|^import androidx" "$F"; then echo "FAIL: Android import leaked into $F"; exit 1; fi
done
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/fadrec/TurnedScreen.java \
  app/src/main/java/com/fadcam/fadrec/Mp4Rotation.java tools/jvm-harness/TurnedScreenTest.java || exit 1
java -cp "$OUT" TurnedScreenTest
