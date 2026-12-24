#!/usr/bin/env bash
# StepCostsTest: VOX-3d, how long a voice clean-up takes and what is left of it, against the Note 9's own times.
#   bash tools/jvm-harness/run-stepcosts.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-stepcosts
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/audio/VoiceCleanChains.java app/src/main/java/com/fadcam/ui/faditor/audio/StepCosts.java \
  tools/jvm-harness/StepCostsTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.audio.StepCostsTest
