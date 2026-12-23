#!/usr/bin/env bash
# The Sprite Lab sheet can never be dragged or pinched out of reach: SheetHoldTest.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK=${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}; SDK=$(cygpath -u "$SDK" 2>/dev/null || echo "$SDK")
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
OUT=tools/jvm-harness/out-sheethold
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -cp "$ANDROID_JAR" -sourcepath tools/jvm-harness/stubs -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SheetHold.java tools/jvm-harness/SheetHoldTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.sprite.SheetHoldTest
