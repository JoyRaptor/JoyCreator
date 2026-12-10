#!/usr/bin/env bash
# W1-P013 playhead rework: bookmarks catch a scrubbing playhead; the time chip grows while scrubbing.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-playheadcatch
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/timeline/PlayheadCatch.java \
  tools/jvm-harness/PlayheadCatchTest.java || exit 1
java -cp "$OUT" PlayheadCatchTest
