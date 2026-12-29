#!/usr/bin/env bash
# A card's web page taken away by Android: how often it is made anew, and what is asked before a film (SlideLossTest).
# And by reading: a card whose page file is gone is told to its view, and what a card says of itself is never in a film.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-slideloss
rm -rf "$OUT"; mkdir -p "$OUT"
S=app/src/main/java/com/fadcam/ui/faditor/slides
javac -nowarn -encoding UTF-8 -d "$OUT" $S/PageLoss.java $S/FilmCards.java tools/jvm-harness/SlideLossTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.slides.SlideLossTest; code=$?
F=app/src/main/java/com/fadcam/ui/faditor
say() { if [ "$1" = 0 ]; then echo "ok    $2"; else echo "FAILED $2"; code=1; fi; }
! grep -q "isFile()) gsv.loadSlide" $F/overlay/TextOverlayLayer.java
say $? "a card on top without its page file is told so"
! grep -qE "html(File)? != null && html(File)?\.(exists|isFile)\(\)" $F/FaditorEditorActivity.java
say $? "so is a full-screen one: the card before it doesn't stay in its place"
[ "$(grep -rl "SlideCalmCard" app/src/main/java | sort | tr '\n' ' ')" = "$S/GeneratedSlideView.java $S/SlideCalmCard.java " ]
say $? "what a card says of itself stands only in the preview's own view"
! grep -rqE "GeneratedSlideView|new [A-Za-z.]*TextOverlayLayer\(" $F/export $S/SlideRender*.java $S/SlideCaptureEngine.java
say $? "and the film is made without the preview's views"
exit $code
