#!/usr/bin/env bash
# RoomLookTest: the phone room's look numbers equal the web pilot's css. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-look.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-look
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/RoomLook.java tools/jvm-harness/RoomLookTest.java || exit 1
java -cp "$OUT" RoomLookTest
