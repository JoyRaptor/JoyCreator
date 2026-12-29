#!/usr/bin/env bash
# An HTML file from the phone as a card's text, off device: HtmlFileTest (its letters, its size, and what isn't one).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-htmlfile
rm -rf "$OUT"; mkdir -p "$OUT"
if [ -n "${JAVA_HOME:-}" ]; then JB="$(cd "$JAVA_HOME" && pwd)/bin/"; else JB=""; fi
"${JB}javac" -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/{NonNull,Nullable}.java \
  app/src/main/java/cc/joycreator/cards/HtmlFile.java app/src/main/java/com/fadcam/ui/faditor/slides/SlideContract.java \
  tools/jvm-harness/HtmlFileTest.java || exit 1
"${JB}java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" cc.joycreator.cards.HtmlFileTest
