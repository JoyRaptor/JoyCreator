#!/usr/bin/env bash
# Job 19: window bar padding after a rotation. Pure Java, seconds.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-barpadding
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -d "$OUT" app/src/main/java/com/fadcam/ui/window/BarPadding.java tools/jvm-harness/BarPaddingTest.java || exit 1
java -cp "$OUT" BarPaddingTest
