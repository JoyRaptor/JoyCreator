#!/usr/bin/env bash
# W1-P015: a picture-in-picture's fade handles reach its sound in the export (ramp behaviour + source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-pipfade
rm -rf "$OUT"; mkdir -p "$OUT"
RAMP=app/src/main/java/com/fadcam/ui/faditor/model/FadeRamp.java
SRC="tools/jvm-harness/PipFadeExportTest.java"
[ -f "$RAMP" ] && SRC="$SRC $RAMP"
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC || exit 1
java -cp "$OUT" PipFadeExportTest
