#!/usr/bin/env bash
# RoomMotionTest: the room moves as the pilot does (audit item 3). Pure Java plus source checks; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-motion.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-motion
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/RoomMotion.java tools/jvm-harness/RoomMotionTest.java || exit 1
java -cp "$OUT" RoomMotionTest
