#!/usr/bin/env bash
# DotLabelsTest: the pins' names on the picture never run together (PARITY row 26). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-dotlabels.sh [old]   (old = the stage's old placement, to see it fail)
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-dotlabels
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/DotLabels.java tools/jvm-harness/DotLabelsTest.java || exit 1
java -Dfault="${1:-none}" -cp "$OUT" DotLabelsTest
