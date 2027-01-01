#!/usr/bin/env bash
# ShownClipTest: STU-looklag, the look goes with the picture on the screen, not with the player's clock. Which clip a picture is of.
# Red by not compiling until motion/ShownClip.java is there.
#   bash tools/jvm-harness/run-shownclip.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-shownclip
rm -rf tools/jvm-harness/out-shownclip; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/ui/faditor/motion/ShownClip.java \
  tools/jvm-harness/motion/ShownClipTest.java || exit 1
[ -f "$OUT/ShownClipTest.class" ] || { echo "no ShownClipTest class: the compile did not run"; exit 1; }
java -cp "$OUT" ShownClipTest
