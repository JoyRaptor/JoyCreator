#!/usr/bin/env bash
# Studio's banner for a film too big to copy: its button, and that it waits for "Added". Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; OUT=$(cygpath -w "$OUT");; *) SEP=":";; esac
javac -nowarn -encoding UTF-8 -sourcepath "tools/jvm-harness/stubs-largefile${SEP}tools/jvm-harness/stubs" -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/LargeFileNote.java tools/jvm-harness/LargeFileNoteTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.LargeFileNoteTest
