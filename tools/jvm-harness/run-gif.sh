#!/usr/bin/env bash
# Job 15: GIF decoder, encoder and clip timing.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-gif
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/gif/*.java tools/jvm-harness/GifTest.java || exit 1
[ -f "$OUT/GifTest.class" ] || { echo "no GifTest class - the compile did not run"; exit 1; }
java -cp "$OUT" GifTest
