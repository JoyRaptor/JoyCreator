#!/usr/bin/env bash
# CardLeadsTest: the arm, head and eye cards lead as the pilot's (parity items 22-25, the rest after lane D2).
# Usage:  bash tools/jvm-harness/run-avatar-cardleads.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-cardleads
rm -rf "$OUT"; mkdir -p "$OUT"
SRC="tools/jvm-harness/stubs/android/util/Log.java $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java')
  app/src/main/java/cc/joycreator/avatar/file/Js.java app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java"
for f in AngleFeatures; do [ -f "app/src/main/java/cc/joycreator/avatar/ui/$f.java" ] && SRC="$SRC app/src/main/java/cc/joycreator/avatar/ui/$f.java"; done
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/CardLeadsTest.java || exit 1
java -cp "$OUT" CardLeadsTest
