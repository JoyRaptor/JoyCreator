#!/usr/bin/env bash
# Library: Undo after Move to Trash (which Trash items a move added). Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-trashundo.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; *) SEP=":";; esac
javac -nowarn -encoding UTF-8 -sourcepath "tools/jvm-harness/stubs-trashundo${SEP}tools/jvm-harness/stubs" -d "$OUT" \
  app/src/main/java/com/fadcam/model/TrashItem.java \
  app/src/main/java/com/fadcam/ui/library/TrashUndo.java \
  tools/jvm-harness/TrashUndoTest.java || exit 1
java -cp "$OUT" TrashUndoTest
