#!/usr/bin/env bash
# Compile and run the file chooser's plain rules with javac alone: no Gradle, no phone.
# Only the Android-free files of cc.joycreator.files are compiled, plus the one folder-core
# class they read (FileKind).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
javac -Xlint:unchecked -encoding UTF-8 --release 11 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java studiokit/src/main/java/com/fadcam/joyfolder/SheetName.java \
  app/src/main/java/cc/joycreator/files/FilePickRules.java app/src/main/java/cc/joycreator/files/FilmRows.java \
  tools/files-tests/FilePickRulesTest.java tools/files-tests/FilmRowsTest.java
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" FilePickRulesTest
java -cp "$OUT" FilmRowsTest
