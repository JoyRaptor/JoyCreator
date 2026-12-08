#!/usr/bin/env bash
# NoFilmCanvasTest - a project with no film previews and exports the same shape (DOOR-4 limit, 12-05). Plain Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-nofilmcanvas
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/model/NoFilmCanvas.java \
  tools/jvm-harness/NoFilmCanvasTest.java || exit 1
java -cp "$OUT" NoFilmCanvasTest
