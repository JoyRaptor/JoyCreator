#!/usr/bin/env bash
# Detect used hard: what is one moment, which pictures are kept, split files, renamed films (forensics/service/MomentRules).
# Usage: bash tools/jvm-harness/run-detectmoments.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-detectmoments
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/forensics/service/MomentRules.java \
  tools/jvm-harness/MomentRulesTest.java || exit 1
java -cp "$OUT" com.fadcam.forensics.service.MomentRulesTest
