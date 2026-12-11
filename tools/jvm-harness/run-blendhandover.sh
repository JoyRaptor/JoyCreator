#!/usr/bin/env bash
# Studio: after a blend the incoming clip starts from the part it played under the blend, even after the outgoing clip ENDED (STU-5p).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-blendhandover
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/BlendHandoverStartTest.java || exit 1
java -cp "$OUT" BlendHandoverStartTest
