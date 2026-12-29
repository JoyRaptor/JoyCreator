#!/usr/bin/env bash
# BitsTest: FR1-bits, the words on a photo's stamp and the size for filming many frames a second.
#   bash tools/jvm-harness/run-bits.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-bits
rm -rf "$OUT"; mkdir -p "$OUT"
J=app/src/main/java/cc/joycreator
javac -nowarn -encoding UTF-8 -d "$OUT" $J/photo/StampWords.java $J/film/QuickSize.java tools/jvm-harness/BitsTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" BitsTest
