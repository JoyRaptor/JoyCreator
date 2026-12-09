#!/usr/bin/env bash
# W1-P015 part 1: preview PiP sound follows the volume curve and fade handles at the playhead (source checks).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-pipsound
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/PipPreviewSoundTest.java || exit 1
java -cp "$OUT" PipPreviewSoundTest "$@"
