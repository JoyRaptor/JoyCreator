#!/usr/bin/env bash
# StageHoverLabelsTest (HOV-b): the Avatar stage's handles tell a hovering pen what they do. Pure Java; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-hoverlabels
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/StageHoverLabels.java tools/jvm-harness/StageHoverLabelsTest.java || exit 1
java -cp "$OUT" StageHoverLabelsTest
