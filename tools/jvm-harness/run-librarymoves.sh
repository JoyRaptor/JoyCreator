#!/usr/bin/env bash
# LIB-v5 (owner 12-17): rename and move recordings and exports; the folder's index follows them. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
OUT=tools/jvm-harness/out-librarymoves.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
SEP=":"; CP="$GSON"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; CP=$(cygpath -w "$GSON");; esac
LIB=app/src/main/java/com/fadcam/ui/library
javac -nowarn -encoding UTF-8 --release 11 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  $LIB/LibraryKind.java $LIB/Find.java $LIB/LibraryItem.java $LIB/LibraryMoves.java \
  tools/jvm-harness/LibraryMovesTest.java || exit 1
java -cp "$OUT${SEP}$CP" LibraryMovesTest
