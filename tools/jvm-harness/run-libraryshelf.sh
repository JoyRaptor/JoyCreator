#!/usr/bin/env bash
# LIB-x2: a new export shows in the Library at once, never vanishing and coming back (LibraryShelf).
# Plain javac, no Gradle. The old way runs as a control and must fail its checks.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-libraryshelf.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
LIB=app/src/main/java/com/fadcam/ui/library
javac -nowarn -encoding UTF-8 --release 11 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java \
  $LIB/LibraryKind.java $LIB/Find.java $LIB/LibraryItem.java $LIB/LibraryShelf.java \
  tools/jvm-harness/LibraryShelfTest.java || exit 1
java -cp "$OUT" LibraryShelfTest
