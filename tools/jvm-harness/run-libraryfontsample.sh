#!/usr/bin/env bash
# LibraryFontSampleTest: the Library font tile's sample line. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-libraryfontsample
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/library/LibraryFontSample.java tools/jvm-harness/LibraryFontSampleTest.java || exit 1
java -cp "$OUT" LibraryFontSampleTest
