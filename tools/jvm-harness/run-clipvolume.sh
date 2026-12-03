#!/usr/bin/env bash
# ClipVolumePlanProbe - STU-E3: a transition piece keeps the clip's drawn volume fade. Pure Java, no Media3.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-clipvolume
rm -rf "$OUT"; mkdir -p "$OUT/stub/androidx/annotation"
echo 'package androidx.annotation; public @interface Nullable {}' > "$OUT/stub/androidx/annotation/Nullable.java"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  "$OUT/stub/androidx/annotation/Nullable.java" \
  app/src/main/java/com/fadcam/ui/faditor/model/VolumeEnvelope.java \
  app/src/main/java/com/fadcam/ui/faditor/export/ClipVolumePlan.java \
  tools/jvm-harness/clipvolume/com/fadcam/ui/faditor/export/ClipVolumePlanProbe.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/export/ClipVolumePlanProbe.class" ] || { echo "no probe class - the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.faditor.export.ClipVolumePlanProbe
