#!/usr/bin/env bash
# StudioPaletteTest: P100 light mode. Dark stays to the digit; light reads on paper white and warm off-white; the switch. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-studiopalette
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java studiokit/src/main/java/com/fadcam/ui/faditor/StudioMode.java tools/jvm-harness/StudioPaletteTest.java || exit 1
java -cp "$OUT" StudioPaletteTest
