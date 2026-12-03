#!/usr/bin/env bash
# Every overlay door goes through OverlayDoor.admit. Usage: bash tools/jvm-harness/run-overlaydoors.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-overlaydoors
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/OverlayDoorsTest.java || exit 1
java -cp "$OUT" OverlayDoorsTest
