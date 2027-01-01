#!/usr/bin/env bash
# WordCutsTest - STU-botstrike: struck words cut the same as when the editor worked it out itself.
set -u
cd "$(dirname "$0")/../.." || exit 1
NOTES=$(find "$HOME/.gradle/caches/modules-2" -name 'annotation-jvm-1*.jar' ! -name '*sources*' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-wordcuts
rm -rf "$OUT"; mkdir -p "$OUT"
M=app/src/main/java/com/fadcam/ui/faditor
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$NOTES" -sourcepath app/src/main/java \
    $M/model/CutSpanMerge.java $M/transcript/Transcript.java $M/transcript/TranscriptWord.java $M/transcript/WordCuts.java \
    tools/jvm-harness/WordCutsTest.java || exit 1
java -cp "$OUT" WordCutsTest
