#!/usr/bin/env bash
# VideoKeepTest: LIB-m1 / LIB-m2, names and FFmpeg commands for keeping a video's sound or one frame.
#   bash tools/jvm-harness/run-videokeep.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-videokeep
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/library/VideoKeep.java \
  app/src/main/java/com/fadcam/ui/player/PlayerRule.java \
  tools/jvm-harness/VideoKeepTest.java || exit 1
[ -f "$OUT/VideoKeepTest.class" ] || { echo "no VideoKeepTest class - the compile did not run"; exit 1; }
java -cp "$OUT" VideoKeepTest
