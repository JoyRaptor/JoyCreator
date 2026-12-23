#!/usr/bin/env bash
# The sprite sheet grid read off a picture's gutters: GridDetectorTest.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK=${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}; SDK=$(cygpath -u "$SDK" 2>/dev/null || echo "$SDK")
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
OUT=tools/jvm-harness/out-griddetector
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -cp "$ANDROID_JAR" -sourcepath tools/jvm-harness/stubs -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteGridDetector.java tools/jvm-harness/GridDetectorTest.java || exit 1
java -cp "$OUT" GridDetectorTest
