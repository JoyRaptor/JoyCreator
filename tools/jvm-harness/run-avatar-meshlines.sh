#!/usr/bin/env bash
# MeshLinesTest: the bend mesh's lines (AVA-p), pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-meshlines.sh [a MeshLines.java to compile instead, e.g. one with a planted fault]
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-meshlines
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=${1:-app/src/main/java/cc/joycreator/avatar/draw/MeshLines.java}
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  "$SRC" tools/jvm-harness/MeshLinesTest.java || exit 1
java -cp "$OUT" MeshLinesTest
