#!/usr/bin/env bash
# Studio preview: which layers take the picture slide (pure Java).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-pictureshift
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/player/PictureShift.java
if grep -n "^import android\|^import androidx" "$SRC"; then
  echo "FAIL: an Android import leaked into PictureShift"
  exit 1
fi
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC" tools/jvm-harness/PictureShiftTest.java || exit 1
java -cp "$OUT" PictureShiftTest
