#!/usr/bin/env bash
# NoFilmCanvasTest: a picture-only project exports in the picture's shape (DR4-d). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-nofilmcanvas
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/NoFilmCanvas.java \
  tools/jvm-harness/NoFilmCanvasTest.java || exit 1
java -cp "$OUT" NoFilmCanvasTest
