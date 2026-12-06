#!/usr/bin/env bash
# DrawnSpanTest - a sound-only project draws its timeline (STU-4, Note 9 12-05). Plain Java, no Android.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-drawnspan
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/timeline/DrawnSpan.java \
  tools/jvm-harness/DrawnSpanTest.java || exit 1
java -cp "$OUT" DrawnSpanTest
