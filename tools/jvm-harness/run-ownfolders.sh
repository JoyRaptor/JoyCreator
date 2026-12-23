#!/usr/bin/env bash
# FR2-d (12-23): the recordings index notices a film that came into the app's own folders by itself. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-ownfolders.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/classes" "$OUT/files"
javac -nowarn -encoding UTF-8 --release 11 -d "$OUT/classes" \
  app/src/main/java/com/fadcam/data/OwnFoldersStamp.java tools/jvm-harness/OwnFoldersStampTest.java || exit 1
java -cp "$OUT/classes" com.fadcam.data.OwnFoldersStampTest "$OUT/files"
