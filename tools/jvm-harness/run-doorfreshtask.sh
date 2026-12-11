#!/usr/bin/env bash
# Debug door: opening Studio starts a fresh task, so a stale task (a leftover system chooser) cannot come back in its place.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-doorfreshtask
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/DoorFreshStudioTaskTest.java || exit 1
java -cp "$OUT" DoorFreshStudioTaskTest
