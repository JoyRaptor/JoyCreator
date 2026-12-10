#!/usr/bin/env bash
# JoybotFirstsTest: reporting a first (first project / export / drawing) never throws, even with no preferences
# (Studio's harness stub Context). Pure Java against tools/jvm-harness/stubs; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
OUT=tools/jvm-harness/out-joybot-firsts
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$ANDROID_JAR" -sourcepath "tools/jvm-harness/stubs;app/src/main/java" \
  tools/jvm-harness/JoybotFirstsTest.java || exit 1
java -cp "$OUT;$ANDROID_JAR" JoybotFirstsTest
