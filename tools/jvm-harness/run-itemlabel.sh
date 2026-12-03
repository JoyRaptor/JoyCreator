#!/usr/bin/env bash
# ItemLabelTest: the pure naming rules (drawer title, missing-file text, rename as one undo step). Needs only a JDK.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-itemlabel
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs app/src/main/java/com/fadcam/ui/faditor/model/ItemLabel.java \
  tools/jvm-harness/ItemLabelTest.java 2>&1 | grep -v "^Note" ; [ -f "$OUT/ItemLabelTest.class" ] || { echo "COMPILE FAILED"; exit 1; }
java -cp "$OUT" ItemLabelTest
