#!/usr/bin/env bash
# SpokenWordsTest: P073 voiceover from typed words (what is spoken, the clip label, offline voice choice).
#   bash tools/jvm-harness/run-spokenwords.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-spokenwords
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/audio/SpokenWords.java \
  tools/jvm-harness/SpokenWordsTest.java || exit 1
[ -f "$OUT/SpokenWordsTest.class" ] || { echo "no SpokenWordsTest class — the compile did not run"; exit 1; }
java -cp "$OUT" SpokenWordsTest
