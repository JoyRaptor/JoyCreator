#!/usr/bin/env bash
# W1-P015: a PiP's first volume keyframe is applied once, not twice, in the export (source checks + gain maths).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-pipkeytwice
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" tools/jvm-harness/PipKeyTwiceTest.java \
    app/src/main/java/com/fadcam/ui/faditor/model/VolumeEnvelope.java || exit 1
java -cp "$OUT" PipKeyTwiceTest "$@"
