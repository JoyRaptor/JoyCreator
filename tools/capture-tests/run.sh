#!/usr/bin/env bash
# The new Capture screen's pure rules (REB-CAM step 2): mode memory and its order, elapsed time, time left,
# the three facts' words, the first-times hint, the pinch and the brightness slide; the lens row. Plain javac, no Gradle.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT=$(mktemp -d)
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) OUT=$(cygpath -w "$OUT");; esac
javac -encoding UTF-8 --release 11 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/capture/CaptureRule.java tools/capture-tests/CaptureRuleTest.java \
  app/src/main/java/com/fadcam/ui/capture/LensRule.java tools/capture-tests/LensRuleTest.java
java -cp "$OUT" CaptureRuleTest
java -cp "$OUT" LensRuleTest
