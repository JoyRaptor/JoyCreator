#!/usr/bin/env bash
# PictureRefsTest (BOT4-d): the open drawing as a picture reference (long side at most 1024 px, a PNG data: URL, the
# attached picture and the drawing kept up to what the model takes) and the starting-revision decision (a finished
# picture never replaces strokes made while it ran). Pure Java, no Gradle.
#
# Usage:  bash tools/jvm-harness/run-picturerefs.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-picturerefs
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PictureRefs.java \
  tools/jvm-harness/PictureRefsTest.java || exit 1
java -cp "$OUT" PictureRefsTest
