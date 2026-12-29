#!/usr/bin/env bash
# A card's web page taken away by Android: how often it is made anew, and what is asked before a film (SlideLossTest).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-slideloss
rm -rf "$OUT"; mkdir -p "$OUT"
S=app/src/main/java/com/fadcam/ui/faditor/slides
javac -nowarn -encoding UTF-8 -d "$OUT" $S/PageLoss.java $S/FilmCards.java tools/jvm-harness/SlideLossTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.slides.SlideLossTest
