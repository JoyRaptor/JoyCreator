#!/usr/bin/env bash
# AutoCutoutTest: the Cut out door (P051) on a made-up picture. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-cutout.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-cutout
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/avatar/intake/SheetCutter.java \
  app/src/main/java/cc/joycreator/avatar/intake/AutoCutout.java \
  tools/jvm-harness/AutoCutoutTest.java || exit 1
java -cp "$OUT" AutoCutoutTest
