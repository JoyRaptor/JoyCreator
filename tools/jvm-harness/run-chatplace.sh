#!/usr/bin/env bash
# TAB-1 K7: where Joybot's chat stands on a wide window (pure Java).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-chatplace
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/lobby/arrival/ChatPlace.java
if grep -n "^import android\|^import androidx" "$SRC"; then
  echo "FAIL: an Android import leaked into ChatPlace"
  exit 1
fi
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC" tools/jvm-harness/ChatPlaceTest.java || exit 1
java -cp "$OUT" ChatPlaceTest
