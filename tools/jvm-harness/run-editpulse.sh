#!/usr/bin/env bash
# EditPulseTest: STU-8 A-1, many edits in a frame give one redraw; a redraw that edits does not loop.
#   bash tools/jvm-harness/run-editpulse.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-editpulse
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/EditPulse.java \
  tools/jvm-harness/EditPulseTest.java || exit 1
[ -f "$OUT/EditPulseTest.class" ] || { echo "no EditPulseTest class - the compile did not run"; exit 1; }
java -cp "$OUT" EditPulseTest
