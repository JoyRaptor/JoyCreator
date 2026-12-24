#!/usr/bin/env bash
# Edge hunt 12-24: Studio's sound copy read a piece at a time (a two-hour song).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-mappedshorts
rm -rf tools/jvm-harness/out-mappedshorts; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/waveform/MappedShorts.java \
  tools/jvm-harness/com/fadcam/ui/faditor/waveform/MappedShortsTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.waveform.MappedShortsTest
