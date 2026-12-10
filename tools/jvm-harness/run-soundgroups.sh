#!/usr/bin/env bash
# SoundGroupsTest: W1-P020 sound groups (gain, mute, undo, save, one stem per group).
#   bash tools/jvm-harness/run-soundgroups.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-soundgroups
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/SoundGroups.java \
  app/src/main/java/com/fadcam/ui/faditor/export/StemPlan.java \
  tools/jvm-harness/SoundGroupsTest.java || exit 1
[ -f "$OUT/SoundGroupsTest.class" ] || { echo "no SoundGroupsTest class — the compile did not run"; exit 1; }
java -cp "$OUT" SoundGroupsTest
