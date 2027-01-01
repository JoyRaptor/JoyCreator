#!/usr/bin/env bash
# WordsApartTest - STU-wordsask: words the page and the film disagree about, and the answers.
set -u
cd "$(dirname "$0")/../.." || exit 1
NOTES=$(find "$HOME/.gradle/caches/modules-2" -name 'annotation-jvm-1*.jar' ! -name '*sources*' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-wordsapart
rm -rf "$OUT"; mkdir -p "$OUT"
M=app/src/main/java/com/fadcam/ui/faditor
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$NOTES" -sourcepath app/src/main/java \
    $M/model/CutSpanMerge.java $M/transcript/Transcript.java $M/transcript/TranscriptWord.java $M/transcript/WordCuts.java $M/transcript/WordsApart.java \
    tools/jvm-harness/WordsApartTest.java || exit 1
java -cp "$OUT" WordsApartTest
