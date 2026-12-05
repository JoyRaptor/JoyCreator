#!/usr/bin/env bash
# TAB-1 K7b, every room: one undo step per Joybot request when his changes land live in a room (pure Java).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-livesteps
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/ai/LiveSteps.java
if grep -n "^import android\|^import androidx" "$SRC"; then
  echo "FAIL: an Android import leaked into LiveSteps"
  exit 1
fi
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC" tools/jvm-harness/LiveStepsTest.java || exit 1
java -cp "$OUT" LiveStepsTest
