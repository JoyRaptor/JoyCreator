#!/usr/bin/env bash
# Compile and run the Library's pure-logic tests with plain javac: no Gradle, so it never competes
# with the watcher. Only the Android-free files of com.fadcam.ui.library are compiled, plus the one
# folder-core class they read (FileKind).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
LIB=app/src/main/java/com/fadcam/ui/library
javac -Xlint:unchecked -encoding UTF-8 --release 11 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java studiokit/src/main/java/com/fadcam/joyfolder/SheetName.java \
  $LIB/LibraryKind.java $LIB/LibraryItem.java $LIB/LibraryClassifier.java \
  $LIB/Find.java $LIB/LibraryFilter.java $LIB/LibrarySections.java $LIB/LibraryClock.java $LIB/SheetLinks.java $LIB/LibraryPreviewPlan.java $LIB/SupplySwatch.java $LIB/VideoLengthRule.java $LIB/RowsDiff.java \
  tools/library-tests/LibraryTests.java tools/library-tests/LibraryPreviewPlanTest.java tools/library-tests/FindTest.java tools/library-tests/RowsDiffTest.java tools/library-tests/LibraryFullTest.java
java -cp "$OUT" LibraryTests
java -cp "$OUT" LibraryPreviewPlanTest
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" FindTest
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" LibraryFullTest
java -cp "$OUT" com.fadcam.ui.library.RowsDiffTest
