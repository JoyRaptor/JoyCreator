#!/usr/bin/env bash
# LookStandInTest: STU-8l, a TextLab title draws its last look picture scaled instead of flashing plain words.
#   bash tools/jvm-harness/run-lookstandin.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-lookstandin
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/overlay/LookStandIn.java \
  tools/jvm-harness/LookStandInTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/overlay/LookStandInTest.class" ] || { echo "no LookStandInTest class — the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.faditor.overlay.LookStandInTest
