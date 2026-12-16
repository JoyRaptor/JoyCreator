#!/usr/bin/env bash
# STU-8ab: a film frame held as a picture (a still loop's hold) comes back through the export's picture step in its
# own shade (StillFrameShadeTest). No Android classes. --old (the frame written as it is) must fail.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-stillshade
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/export/StillFrameShade.java tools/jvm-harness/StillFrameShadeTest.java || exit 1
java -cp "$OUT" StillFrameShadeTest || exit 1
if java -cp "$OUT" StillFrameShadeTest --old > "$OUT/old.log" 2>&1; then
    echo "NEGATIVE CONTROL FAILED: the frame written as it is passed"; exit 1
fi
echo "negative control: the frame written as it is was rejected ($(grep -m1 'worst round trip' "$OUT/old.log"))"
