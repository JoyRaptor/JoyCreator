#!/usr/bin/env bash
# FilmSizeTest: the film's pixel size for every shape, and what an export size makes of it (STU-g1). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-filmsize
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/FilmSize.java \
  app/src/main/java/com/fadcam/ui/faditor/model/ExportSettings.java \
  tools/jvm-harness/FilmSizeTest.java || exit 1
java -cp "$OUT" FilmSizeTest
