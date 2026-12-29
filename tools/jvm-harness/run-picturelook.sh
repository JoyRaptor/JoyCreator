#!/usr/bin/env bash
# FREE-1: our own picture viewer's zoom and words. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-picturelook.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/look/PictureFit.java \
  app/src/main/java/cc/joycreator/look/PictureCaption.java \
  tools/jvm-harness/PictureLookTest.java || exit 1
java -Dstdout.encoding=UTF-8 -cp "$OUT" PictureLookTest
