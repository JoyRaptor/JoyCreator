#!/usr/bin/env bash
# LibraryTagIndexTest: the Library-wide B-roll index rules (BOT-4 M8), off device. Pure Java, no Gradle.
#
# Usage:  bash tools/jvm-harness/run-libindex.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-libindex
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/LibraryTagIndex.java \
  tools/jvm-harness/LibraryTagIndexTest.java || exit 1
[ -f "$OUT/LibraryTagIndexTest.class" ] || { echo "no LibraryTagIndexTest class - compile did not run"; exit 1; }
java -cp "$OUT" LibraryTagIndexTest
