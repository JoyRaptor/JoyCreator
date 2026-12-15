#!/usr/bin/env bash
# TapeLabelTest: STU-8s, a tape shows the object's own name, cut to fit, and keeps its kind label otherwise.
#   bash tools/jvm-harness/run-tapelabel.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-tapelabel
mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/timeline/TapeLabel.java \
  tools/jvm-harness/TapeLabelTest.java || exit 1
[ -f "$OUT/TapeLabelTest.class" ] || { echo "no TapeLabelTest class - the compile did not run"; exit 1; }
java -cp "$OUT" TapeLabelTest
