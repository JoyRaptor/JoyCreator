#!/usr/bin/env bash
# W1-P091: the Capture home's storage ring (fraction, percent, palette colour thresholds). Pure Java, seconds.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-storagegauge
rm -rf "$OUT"; mkdir -p "$OUT"
D=studiokit/src/main/java/com/fadcam/ui/faditor
javac -nowarn -encoding UTF-8 -d "$OUT" $D/Studio.java $D/StorageGauge.java tools/jvm-harness/StorageGaugeTest.java 2>&1 | grep -v "^Note"
[ -f "$OUT/StorageGaugeTest.class" ] || { echo "COMPILE FAILED"; exit 1; }
java -cp "$OUT" StorageGaugeTest
