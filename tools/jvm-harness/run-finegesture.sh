#!/usr/bin/env bash
# The fine-drag slider: every drag is one undo step, however it starts.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-finegesture
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/tools

javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC/FineGesture.java" tools/jvm-harness/FineGestureTest.java || exit 1
java -cp "$OUT" FineGestureTest || exit 1
grep -q "gesture.enterFine()" "$SRC/FineSeekBar.java" || { echo "FAIL: FineSeekBar does not use FineGesture"; exit 1; }
echo "ok   FineSeekBar announces its fine drags"
