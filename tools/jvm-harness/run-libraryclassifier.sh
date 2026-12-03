#!/usr/bin/env bash
# LibraryClassifierTest: which Library kind each file name lands in. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-libraryclassifier
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java \
  app/src/main/java/com/fadcam/ui/library/LibraryKind.java \
  app/src/main/java/com/fadcam/ui/library/LibraryClassifier.java \
  tools/jvm-harness/LibraryClassifierTest.java || exit 1
java -cp "$OUT" LibraryClassifierTest
