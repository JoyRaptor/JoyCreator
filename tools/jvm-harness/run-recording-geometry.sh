#!/usr/bin/env bash
# FadRec: recording size follows the screen, bubble crops not stretches, consent reuse (pure Java).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-recgeom
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/com/fadcam/fadrec/RecordingGeometry.java
if [ -f "$F" ] && grep -n "^import android\|^import androidx" "$F"; then echo "FAIL: Android import leaked"; exit 1; fi
javac -nowarn -encoding UTF-8 -d "$OUT" "$F" tools/jvm-harness/RecordingGeometryTest.java || exit 1
java -cp "$OUT" RecordingGeometryTest
