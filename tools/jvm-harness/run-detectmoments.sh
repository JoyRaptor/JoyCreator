#!/usr/bin/env bash
# Detect used hard: what is one moment, which pictures are kept, split files, renamed films (forensics/service/MomentRules),
# and what its gallery shows (forensics/ui/MomentSieve).
# Usage: bash tools/jvm-harness/run-detectmoments.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-detectmoments
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/com/fadcam/forensics
javac -nowarn -encoding UTF-8 -d "$OUT" $F/service/MomentRules.java tools/jvm-harness/MomentRulesTest.java \
  $F/data/local/model/ForensicsSnapshotWithMedia.java $F/ui/MomentSieve.java tools/jvm-harness/MomentSieveTest.java \
  $F/ui/MomentWall.java tools/jvm-harness/MomentWallTest.java \
  $F/ui/MomentExport.java tools/jvm-harness/MomentExportTest.java \
  $F/data/local/model/SeenAt.java $F/ui/MomentHours.java tools/jvm-harness/MomentHoursTest.java || exit 1
java -cp "$OUT" com.fadcam.forensics.service.MomentRulesTest || exit 1
java -cp "$OUT" com.fadcam.forensics.ui.MomentSieveTest || exit 1
java -cp "$OUT" com.fadcam.forensics.ui.MomentWallTest || exit 1
java -cp "$OUT" com.fadcam.forensics.ui.MomentExportTest || exit 1
java -cp "$OUT" com.fadcam.forensics.ui.MomentHoursTest
