#!/usr/bin/env bash
# SoundPastTest: STU-1tp, the earlier moments of the song a VisLab look hears after a jump.
#   bash tools/jvm-harness/run-soundpast.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-soundpast
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/vislab/audio/Features.java \
  app/src/main/java/com/fadcam/vislab/studio/SoundPast.java \
  tools/jvm-harness/SoundPastTest.java || exit 1
java -cp "$OUT" com.fadcam.vislab.studio.SoundPastTest
rc=$?; rm -rf "$OUT"; exit $rc
