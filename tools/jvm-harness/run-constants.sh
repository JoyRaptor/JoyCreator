#!/usr/bin/env bash
# ConstantsPinTest: FR1-bits, no value in com.fadcam.Constants changes under the settings and files people already have.
#   bash tools/jvm-harness/run-constants.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-constants
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/ConstantsPinTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" ConstantsPinTest "$@"
