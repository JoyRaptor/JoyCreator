#!/usr/bin/env bash
# FREE-1: the classic Records and Studio list tabs open the Library instead. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-classictabs.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/library/LibraryKind.java \
  app/src/main/java/com/fadcam/ui/ClassicTabs.java \
  tools/jvm-harness/ClassicTabsTest.java || exit 1
java -cp "$OUT" ClassicTabsTest
