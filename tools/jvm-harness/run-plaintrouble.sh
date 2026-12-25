#!/usr/bin/env bash
# PlainTroubleTest: plain words when the speech model cannot be fetched; the app's own process told from an export's. No Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-plaintrouble
rm -rf "$OUT"; mkdir -p "$OUT/r/com/fadcam"
echo 'package com.fadcam; public final class R { public static final class string { public static final int transcript_model_no_internet = 1, transcript_no_room = 2; } }' > "$OUT/r/com/fadcam/R.java"
javac -nowarn -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT" "$OUT/r/com/fadcam/R.java" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  app/src/main/java/com/fadcam/ui/faditor/transcript/SpeechTrouble.java app/src/main/java/com/fadcam/utils/AppProcess.java \
  tools/jvm-harness/PlainTroubleTest.java || exit 1
java -cp "$OUT" PlainTroubleTest
