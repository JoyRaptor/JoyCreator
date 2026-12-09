#!/usr/bin/env bash
# PaneSwipeTest: the rule for swiping between SpriteLab's panes (P060). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-paneswipe
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/PaneSwipe.java \
  tools/jvm-harness/PaneSwipeTest.java || exit 1
java -cp "$OUT" PaneSwipeTest
