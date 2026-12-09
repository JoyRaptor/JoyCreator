#!/usr/bin/env bash
# SheetReloadDecisionTest: SpriteLab's reload rule after Joybot changed the file (P063). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sheetreload
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SheetReloadDecision.java \
  tools/jvm-harness/SheetReloadDecisionTest.java || exit 1
java -cp "$OUT" SheetReloadDecisionTest
