#!/usr/bin/env bash
# LookFallbackTest: VisLab look fallback notice rules (VL-01), off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-lookfallback
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/vislab/studio/LookFallback.java \
  tools/jvm-harness/LookFallbackTest.java || exit 1
java -cp "$OUT" LookFallbackTest
