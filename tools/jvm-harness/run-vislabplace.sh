#!/usr/bin/env bash
# TAB-1: where VisLab's editor drawer stands on a wide window, and what moves for it.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
ANNOT=$(find "$HOME/.gradle/caches/modules-2" -path '*androidx.annotation*' -name 'annotation-jvm-*.jar' ! -name '*sources*' 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-vislabplace
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$ANDROID_JAR;$ANNOT" \
  app/src/main/java/com/fadcam/ui/faditor/tools/DrawerPlace.java \
  app/src/main/java/com/fadcam/vislab/room/RoomPlace.java \
  app/src/main/java/com/fadcam/ui/faditor/tools/DrawerSpot.java \
  tools/jvm-harness/VisLabPlaceTest.java || exit 1
java -cp "$OUT;$ANDROID_JAR" VisLabPlaceTest
