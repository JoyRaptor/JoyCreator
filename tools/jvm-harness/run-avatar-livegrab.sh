#!/usr/bin/env bash
# LiveGrabTest: fingers on a live stage. A finger on the head turns the head and never takes the body; hands, feet, several at once.
# Pure Java.  Usage:  bash tools/jvm-harness/run-avatar-livegrab.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-livegrab
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/avatar/ui/StageFingers.java \
  app/src/main/java/cc/joycreator/avatar/ui/LiveGrab.java \
  tools/jvm-harness/LiveGrabTest.java || exit 1
java -cp "$OUT" LiveGrabTest
