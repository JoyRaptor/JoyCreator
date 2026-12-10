#!/usr/bin/env bash
# ChatKeepTest (P070): Joybot's chat kept with each project. Pure Java plus the PC stand-in for org.json; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-chatkeep
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/ai/ChatKeep.java
if grep -n "^import android\|^import androidx" "$SRC"; then
  echo "FAIL: an Android import leaked into ChatKeep"
  exit 1
fi
javac -nowarn -encoding UTF-8 -d "$OUT" $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') "$SRC" tools/jvm-harness/ChatKeepTest.java || exit 1
java -cp "$OUT" ChatKeepTest
