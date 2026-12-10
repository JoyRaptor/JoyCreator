#!/usr/bin/env bash
# DR4-b (2026-12-09): a picture handed to a Studio project twice lands on the layer already holding it.
# The REAL SamePicture. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-samepicture.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-samepicture.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java" \
  app/src/main/java/com/fadcam/ui/faditor/SamePicture.java tools/jvm-harness/SamePictureTest.java || exit 1
java -cp "$OUT" SamePictureTest
